package lab.payments;

import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class ReturnController {
    private final PaymentService service;

    ReturnController(PaymentService service) {
        this.service = service;
    }

    // This browser request can only read the result of the webhook.
    @GetMapping("/return/{id}")
    String receipt(@PathVariable UUID id, Model model) {
        PaymentView payment = service.get(id);
        model.addAttribute("payment", payment);
        model.addAttribute("displayAmount", java.math.BigDecimal.valueOf(payment.amount(), 2).toPlainString());
        return "receipt";
    }
}
