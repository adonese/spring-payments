package lab.payments;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
class PaymentController {
    private final PaymentService service;

    PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<PaymentView> create(
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[a-zA-Z0-9._:-]{1,128}") String key,
            @Valid @RequestBody CreatePayment request) {
        PaymentView payment = service.create(key, request);
        return ResponseEntity.created(URI.create("/api/v1/payments/" + payment.paymentId())).body(payment);
    }

    @GetMapping("/{id}")
    PaymentView get(@PathVariable UUID id) {
        return service.get(id);
    }
}
