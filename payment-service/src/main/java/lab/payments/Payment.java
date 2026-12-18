package lab.payments;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {
    public enum Status { CREATED, PENDING, SUCCEEDED, FAILED }

    @Id
    private UUID id;
    private String idempotencyKey;
    private String merchantReference;
    private long amount;
    private String currency;
    @Enumerated(EnumType.STRING)
    private Status status;
    private UUID sessionId;
    private String redirectUrl;
    private UUID eventId;

    protected Payment() {} // JPA loads the row through this constructor.

    boolean matches(CreatePayment request) {
        return merchantReference.equals(request.merchantReference())
                && amount == request.amount() && currency.equals(request.currency());
    }

    void complete(PaymentEvent event) {
        if (sessionId == null || !sessionId.equals(event.sessionId()) || !id.equals(event.paymentId())
                || amount != event.amount() || !currency.equals(event.currency())) {
            throw new IllegalStateException("Payment details do not match the checkout");
        }
        Status result = switch (event.outcome()) {
            case SUCCEEDED -> Status.SUCCEEDED;
            case FAILED -> Status.FAILED;
        };
        if (status == result) return; // A retry has no second effect.
        if (status != Status.PENDING) throw new IllegalStateException("Payment already finalized");
        status = result;
        eventId = event.eventId();
    }

    PaymentView view() {
        return new PaymentView(id, merchantReference, amount, currency, status, redirectUrl);
    }
}
