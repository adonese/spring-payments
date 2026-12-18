package lab.payments;

import jakarta.validation.constraints.*;

public record CreatePayment(
        @NotBlank @Size(max = 80) String merchantReference,
        @Positive long amount,
        @NotNull @Pattern(regexp = "AED") String currency) {
}
