package lab.psp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HexFormat;
import static java.nio.charset.StandardCharsets.UTF_8;

@Component
class WebhookSender {
    private final RestClient client;
    private final ObjectMapper mapper;
    private final String secret;

    WebhookSender(RestClient.Builder builder, ObjectMapper mapper,
                  @Value("${payment.base-url}") String origin, @Value("${psp.secret}") String secret) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        client = builder.baseUrl(origin).requestFactory(factory).build();
        this.mapper = mapper;
        this.secret = secret;
    }

    void deliver(CheckoutController.Event event) {
        byte[] body = mapper.writeValueAsBytes(event);
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(UTF_8));
            String signature = HexFormat.of().formatHex(mac.doFinal(body));
            client.post().uri("/api/v1/webhooks/psp")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Timestamp", timestamp)
                    .header("X-Signature", signature)
                    .body(body).retrieve().toBodilessEntity();
        } catch (GeneralSecurityException | RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Reopen checkout to retry delivery", e);
        }
    }
}
