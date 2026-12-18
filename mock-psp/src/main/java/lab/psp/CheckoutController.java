package lab.psp;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
class CheckoutController {
    record Request(@NotNull UUID paymentId, @Positive long amount, @NotNull @Pattern(regexp = "AED") String currency) {}
    record Session(UUID sessionId, Request request) {}
    record Checkout(UUID sessionId, String redirectUrl) {}
    enum Outcome { SUCCEEDED, FAILED }
    record Event(UUID eventId, UUID paymentId, UUID sessionId, long amount, String currency, Outcome outcome) {}

    private final ConcurrentHashMap<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Event> decisions = new ConcurrentHashMap<>();
    private final WebhookSender sender;
    private final String origin;

    CheckoutController(WebhookSender sender, @Value("${payment.base-url}") String origin) {
        this.sender = sender;
        this.origin = origin;
    }

    @PostMapping("/sessions")
    @ResponseBody
    Checkout create(@Valid @RequestBody Request request) {
        Session session = sessions.computeIfAbsent(request.paymentId(), id -> new Session(UUID.randomUUID(), request));
        if (!session.request().equals(request)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return new Checkout(session.sessionId(), "http://127.0.0.1:9090/checkout/" + request.paymentId());
    }

    @GetMapping("/checkout/{id}")
    String checkout(@PathVariable UUID id, Model model) {
        Session session = find(id);
        model.addAttribute("checkout", session);
        model.addAttribute("displayAmount", java.math.BigDecimal.valueOf(session.request().amount(), 2).toPlainString());
        model.addAttribute("decision", decisions.get(id));
        model.addAttribute("receipt", origin + "/return/" + id);
        return "checkout";
    }

    @PostMapping("/checkout/{id}")
    String settle(@PathVariable UUID id, @RequestParam UUID sessionId, @RequestParam Outcome outcome) {
        Session session = find(id);
        if (!session.sessionId().equals(sessionId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Request request = session.request();
        // Repeated submissions re-deliver the same event, even after a lost response.
        Event event = decisions.computeIfAbsent(id, key -> new Event(UUID.randomUUID(), key, sessionId,
                request.amount(), request.currency(), outcome));
        if (event.outcome() != outcome) throw new ResponseStatusException(HttpStatus.CONFLICT);
        sender.deliver(event);
        return "redirect:" + origin + "/return/" + id;
    }

    private Session find(UUID id) {
        Session session = sessions.get(id);
        if (session == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown checkout");
        return session;
    }
}
