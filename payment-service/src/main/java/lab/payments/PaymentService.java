package lab.payments;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
class PaymentService {
    private final PaymentRepository payments;
    private final PaymentGateway gateway;

    PaymentService(PaymentRepository payments, PaymentGateway gateway) {
        this.payments = payments;
        this.gateway = gateway;
    }

    // Deliberately no transaction around the network call.
    PaymentView create(String key, CreatePayment request) {
        payments.reserve(UUID.randomUUID(), key, request.merchantReference(), request.amount(), request.currency());
        Payment payment = payments.findByIdempotencyKey(key).orElseThrow();
        if (!payment.matches(request)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Key already used for a different request");
        }
        PaymentView view = payment.view();
        if (view.status() != Payment.Status.CREATED) return view;

        try {
            PaymentGateway.Checkout checkout = gateway.open(view);
            payments.attachSession(view.paymentId(), checkout.sessionId(), checkout.redirectUrl());
            return get(view.paymentId());
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Retry with the same idempotency key", e);
        }
    }

    PaymentView get(UUID id) {
        return payments.findById(id).orElseThrow(PaymentService::notFound).view();
    }

    @Transactional
    public void receive(PaymentEvent event) {
        Payment payment = payments.lockById(event.paymentId()).orElseThrow(PaymentService::notFound);
        try {
            payment.complete(event); // JPA writes the change on commit.
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown payment");
    }
}
