package mz.nodi.billing;

import com.fasterxml.jackson.databind.*;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
final class PaySuite {
    private static final String BASE = "https://paysuite.tech/api/v1/payments";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final String token;
    private final boolean enabled;

    PaySuite(Environment env) {
        token = env.getProperty("PAYSUITE_TOKEN", "").trim();
        enabled = Arrays.equals(env.getActiveProfiles(), new String[]{"production"})
                && env.getProperty("NODI_PAYMENTS_ENABLED", Boolean.class, false);
        if (enabled && token.isEmpty()) throw new IllegalStateException("Missing PaySuite token");
    }

    boolean enabled() { return enabled; }

    record Order(UUID reference, long gross, String method) {
        String code() { return reference.toString().replace("-", ""); }
        BigDecimal amount() { return BigDecimal.valueOf(gross, 2); }
    }
    record Checkout(String id, String url) {}

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private JsonNode call(String suffix, Map<String,Object> body) {
        if (!enabled) throw unavailable();
        try {
            var request = HttpRequest.newBuilder(URI.create(BASE + suffix))
                .timeout(Duration.ofSeconds(7)).header("Accept","application/json")
                .header("Authorization","Bearer " + token);
            if (body != null) request.header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)));
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != (body == null ? 200 : 201)) throw unavailable();
            var root = json.readTree(response.body());
            if (root == null || !"success".equals(root.path("status").asText())) throw unavailable();
            return root.path("data");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (java.io.IOException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    static void match(Order order, JsonNode data) {
        if (!order.code().equals(data.path("reference").asText())
            || !data.path("amount").isNumber()
            || order.amount().compareTo(data.path("amount").decimalValue()) != 0
            || !"MZN".equals(data.path("currency").asText("MZN"))
            || !order.method().equalsIgnoreCase(data.path("method").asText(order.method())))
            throw unavailable();
    }

    Checkout create(Order order) {
        var data = call("", Map.of("amount",order.amount(),"reference",order.code(),
                "description","NODI","method",order.method().toLowerCase(Locale.ROOT)));
        return checkout(order,data);
    }

    static Checkout checkout(Order order, JsonNode data) {
        match(order,data);
        String id = data.path("id").asText("");
        String url = data.path("checkout_url").asText("");
        if (!id.matches("[A-Z0-9]{26}") || !url.startsWith("https://paysuite.tech/checkout/")
                || !"pending".equals(data.path("status").asText())) throw unavailable();
        return new Checkout(id,url);
    }

    Optional<String> verify(Order order, String id) {
        if (!id.matches("[A-Z0-9]{26}")) throw unavailable();
        return receipt(order,id,call("/"+id,null));
    }

    static Optional<String> receipt(Order order, String id, JsonNode data) {
        match(order,data);
        if (!id.equals(data.path("id").asText())) throw unavailable();
        var transaction = data.path("transaction");
        String receipt = transaction.path("transaction_id").asText("");
        if (!"completed".equals(data.path("status").asText())
                || !"completed".equals(transaction.path("status").asText())
                || receipt.isBlank() || receipt.length()>180) return Optional.empty();
        return Optional.of(receipt);
    }
}
