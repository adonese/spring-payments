package lab.payments;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

import static java.nio.charset.StandardCharsets.UTF_8;

@RestController
class WebhookController {
    private final PaymentService service;
    private final ObjectMapper mapper;
    private final String secret;

    WebhookController(PaymentService service, ObjectMapper mapper, @Value("${psp.secret}") String secret) {
        this.service = service;
        this.mapper = mapper;
        this.secret = secret;
    }

    @PostMapping(path = "/api/v1/webhooks/psp", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void webhook(@RequestHeader("X-Timestamp") long timestamp, @RequestHeader("X-Signature") String signature,
                 @RequestBody byte[] body) throws GeneralSecurityException {
        if (!authentic(timestamp, signature, body)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired signature");
        }
        PaymentEvent event;
        try {
            event = mapper.readValue(body, PaymentEvent.class);
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid event");
        }
        if (event == null || event.eventId() == null || event.paymentId() == null
                || event.sessionId() == null || event.outcome() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing event fields");
        }
        service.receive(event);
    }

    private boolean authentic(long timestamp, String signature, byte[] body) throws GeneralSecurityException {
        long now = Instant.now().getEpochSecond();
        if (timestamp < now - 300 || timestamp > now + 300 || signature.length() != 64) return false;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(UTF_8), "HmacSHA256"));
        mac.update((timestamp + ".").getBytes(UTF_8));
        String expected = HexFormat.of().formatHex(mac.doFinal(body));
        return MessageDigest.isEqual(expected.getBytes(UTF_8), signature.getBytes(UTF_8));
    }
}
