package lab.payments;

import java.util.UUID;

record PaymentEvent(UUID eventId, UUID paymentId, UUID sessionId, long amount,
                    String currency, Outcome outcome) {
    enum Outcome { SUCCEEDED, FAILED }
}
