package lab.payments;

import java.util.UUID;

public record PaymentView(UUID paymentId, String merchantReference, long amount, String currency,
                          Payment.Status status, String redirectUrl) {
}
