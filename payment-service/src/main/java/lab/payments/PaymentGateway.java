package lab.payments;

import java.util.UUID;

interface PaymentGateway {
    record Checkout(UUID sessionId, String redirectUrl) {}

    Checkout open(PaymentView payment);
}
