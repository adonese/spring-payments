package lab.payments;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@Component
class MockPspClient implements PaymentGateway {
    private final RestClient client;
    private final String baseUrl;

    MockPspClient(RestClient.Builder builder, @Value("${psp.base-url}") String baseUrl) {
        this.baseUrl = baseUrl;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        this.client = builder.baseUrl(baseUrl).requestFactory(factory).build();
    }

    private record SessionRequest(UUID paymentId, long amount, String currency) {}

    @Override
    public Checkout open(PaymentView payment) {
        var request = new SessionRequest(payment.paymentId(), payment.amount(), payment.currency());
        Checkout session = client.post().uri("/sessions").body(request)
                .retrieve().body(Checkout.class);
        String expectedUrl = baseUrl + "/checkout/" + payment.paymentId();
        if (session == null || session.sessionId() == null || !expectedUrl.equals(session.redirectUrl())) {
            throw new RestClientException("Invalid checkout response");
        }
        return session;
    }
}
