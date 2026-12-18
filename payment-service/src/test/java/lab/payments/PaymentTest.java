package lab.payments;

import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional // Each database test rolls back its own rows.
class PaymentTest {
    @Autowired PaymentRepository payments;
    private final UUID id = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    @BeforeEach
    void reserveCheckout() {
        payments.reserve(id, "test-" + id, "order-1", 15000, "AED");
        payments.attachSession(id, sessionId, "http://127.0.0.1:9090/checkout/" + id);
    }

    @ParameterizedTest
    @EnumSource(PaymentEvent.Outcome.class)
    void redeliveryIsSafe(PaymentEvent.Outcome outcome) {
        Payment payment = payments.lockById(id).orElseThrow();
        PaymentEvent event = event(outcome);
        payment.complete(event);
        payment.complete(event);
        assertEquals(outcome.name(), payment.view().status().name());
    }

    @Test
    void lateFailureCannotUndoSuccess() {
        Payment payment = payments.lockById(id).orElseThrow();
        payment.complete(event(PaymentEvent.Outcome.SUCCEEDED));

        assertThrows(IllegalStateException.class, () -> payment.complete(event(PaymentEvent.Outcome.FAILED)));
        assertEquals(Payment.Status.SUCCEEDED, payment.view().status());
    }

    @Test
    void mismatchedAmountCannotSettlePayment() {
        Payment payment = payments.lockById(id).orElseThrow();
        var wrongAmount = new PaymentEvent(UUID.randomUUID(), id, sessionId, 1, "AED", PaymentEvent.Outcome.SUCCEEDED);

        assertThrows(IllegalStateException.class, () -> payment.complete(wrongAmount));
        assertEquals(Payment.Status.PENDING, payment.view().status());
    }

    private PaymentEvent event(PaymentEvent.Outcome outcome) {
        return new PaymentEvent(UUID.randomUUID(), id, sessionId, 15000, "AED", outcome);
    }
}
