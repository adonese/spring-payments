package lab.payments;

import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

// Run against the local pair with mvn -pl payment-service -Dtest=PaymentFlowIT test
class PaymentFlowIT {
    private static final String BASE = "http://127.0.0.1:8081";
    private static final String API = BASE + "/api/v1/payments";
    private static final HttpClient CLIENT = HttpClient.newHttpClient(); // Does not follow a redirect.
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final String key = UUID.randomUUID().toString();

    @ParameterizedTest
    @ValueSource(strings = {"SUCCEEDED", "FAILED"})
    void signedCallbackCompletesPaymentEvenWithoutBrowserReturn(String outcome) throws Exception {
        PaymentView payment = createPayment();
        String url = payment.redirectUrl();
        String receipt = BASE + "/return/" + payment.paymentId();
        assertTrue(get(receipt).contains("PENDING"));
        String html = get(url);
        assertTrue(html.contains("AED 150.00"));
        var match = Pattern.compile("name=\"sessionId\" value=\"([a-f0-9-]+)\"").matcher(html);
        assertTrue(match.find());
        String body = "sessionId=" + match.group(1) + "&outcome=" + outcome;
        HttpRequest choice = request(url).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();

        // Simultaneous duplicate deliveries both get acknowledged.
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Integer> first = pool.submit(() -> send(choice).statusCode());
            Future<Integer> second = pool.submit(() -> send(choice).statusCode());
            assertEquals(302, first.get());
            assertEquals(302, second.get());
        }
        PaymentView stored = JSON.readValue(get(API + "/" + payment.paymentId()), PaymentView.class);
        assertEquals(outcome, stored.status().name());
        assertTrue(get(receipt).contains(outcome));
        assertTrue(get(url).contains("Resend " + outcome));
    }

    @Test
    void concurrentCreatesUseOneCheckoutAndConflictingReuseFails() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<PaymentView>>();
            for (int i = 0; i < 5; i++) futures.add(pool.submit(this::createPayment));
            var original = futures.getFirst().get();
            for (var future : futures) assertEquals(original, future.get());
        }
        assertEquals(409, create("15001").statusCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-100", "1.5"})
    void invalidAmountsFail(String amount) throws Exception {
        assertEquals(400, create(amount).statusCode());
    }

    @Test
    void rejectsForgedCallbackBeforeParsingJson() throws Exception {
        HttpRequest forged = request(BASE + "/api/v1/webhooks/psp")
                .header("X-Timestamp", Long.toString(Instant.now().getEpochSecond()))
                .header("X-Signature", "0".repeat(64)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("invalid")).build();
        assertEquals(401, send(forged).statusCode());
    }

    private PaymentView createPayment() throws Exception {
        var result = create("15000");
        assertEquals(201, result.statusCode(), result.body());
        PaymentView payment = JSON.readValue(result.body(), PaymentView.class);
        assertEquals(Payment.Status.PENDING, payment.status());
        return payment;
    }

    private HttpResponse<String> create(String amount) throws Exception {
        String body = """
                {"merchantReference":"it-order","amount":%s,"currency":"AED"}
                """.formatted(amount);
        return send(request(API).header("Idempotency-Key", key).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    private static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10));
    }

    private static String get(String url) throws Exception {
        var response = send(request(url).GET().build());
        assertEquals(200, response.statusCode(), response.body());
        return response.body();
    }

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
