package mz.nodi;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.test.context.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PlanningTest extends ApiTest {
    static HttpServer server;
    private static final Map<String,Double> START = Map.of("lat",-25.95,"lon",32.55);
    private static final Map<String,Double> END = Map.of("lat",-25.96,"lon",32.45);
    private String bearer;

    @DynamicPropertySource
    static void mapUrls(DynamicPropertyRegistry props) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        reply("/route/v1/driving/32.55,-25.95;32.45,-25.96", """
            {"code":"Ok","routes":[{"distance":5000,"duration":1200,
             "geometry":{"coordinates":[[32.55,-25.95],[32.45,-25.96]]},"legs":[]}]}
            """);
        reply("/api/", """
            {"features":[{"properties":{"name":"Parque","city":"Matola"},"geometry":{"coordinates":[32.45,-25.96]}},
                         {"properties":{"name":"Fora"},"geometry":{"coordinates":[0,0]}}]}
            """);
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        props.add("OSRM_URL", () -> url);
        props.add("PHOTON_URL", () -> url);
    }

    static void reply(String path, String payload) {
        server.createContext(path, exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getQuery().contains("q=Alto")) {
                    exchange.sendResponseHeaders(503,-1);
                    return;
                }
                byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type","application/json");
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }
    @AfterAll static void closeMaps() { server.stop(0); }

    private String login() throws Exception {
        return "Bearer " + postJson("auth/otp/verify",answer(request()),200).get("accessToken").asText();
    }
    @BeforeEach void signIn() throws Exception { bearer = login(); }

    @Test void estimatePersistsThreeIndependentPrices() throws Exception {
        var journey = Map.of("origin",START,"destination",END);
        var result = mvc.perform(post("/api/v1/quotes").header("Authorization",bearer)
            .contentType("application/json").content(json.writeValueAsBytes(journey)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("MZN"))
            .andExpect(jsonPath("$.quotes.length()").value(3))
            .andExpect(jsonPath("$.quotes[0].totalCents").value(10000))
            .andExpect(jsonPath("$.quotes[1].totalCents").value(18000))
            .andExpect(jsonPath("$.quotes[2].totalCents").value(25500)).andReturn();
        UUID id = UUID.fromString(json.readTree(result.getResponse().getContentAsByteArray()).at("/quotes/0/id").asText());
        assertEquals("MOTO",db.sql("SELECT fare_snapshot->>'category' FROM quotes WHERE id=? AND expires_at>now()")
            .param(id).query(String.class).single());
        mvc.perform(post("/api/v1/quotes").header("Authorization",bearer).contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("origin",END,"destination",END))))
            .andExpect(status().isUnprocessableEntity());
    }

    @Test void localPlacesSurviveSearchOutage() throws Exception {
        mvc.perform(get("/api/v1/places/autocomplete").param("q","Alto Mae").header("Authorization",bearer))
            .andExpect(status().isOk()).andExpect(jsonPath("$.limited").value(true))
            .andExpect(jsonPath("$.items[0].label").value("Alto Maé A"));
    }

    @Test void searchAndFavoriteOwnership() throws Exception {
        mvc.perform(get("/api/v1/places/autocomplete").param("q","Parque").header("Authorization",bearer))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].label").value("Parque, Matola"));
        String path = "/api/v1/me/favorites";
        var data = json.writeValueAsBytes(Map.of("point",END,"label","Casa"));
        for (int i=0;i<2;i++) {
            mvc.perform(post(path).header("Authorization",bearer).contentType("application/json").content(data))
                .andExpect(status().isOk());
        }
        var result = mvc.perform(get(path).header("Authorization",bearer))
            .andExpect(jsonPath("$.items.length()").value(1)).andReturn();
        var id = json.readTree(result.getResponse().getContentAsByteArray()).at("/items/0/id").asText();
        uniquePhone();
        var other = login();
        mvc.perform(patch(path+"/"+id).header("Authorization",other).contentType("application/json")
            .content("{\"label\":\"Outra\"}")).andExpect(status().isNotFound());
        mvc.perform(delete(path+"/"+id).header("Authorization",other)).andExpect(status().isNoContent());
        mvc.perform(get(path).header("Authorization",bearer)).andExpect(jsonPath("$.items[0].label").value("Casa"));
        mvc.perform(delete(path+"/"+id).header("Authorization",bearer)).andExpect(status().isNoContent());
        mvc.perform(get(path).header("Authorization",bearer)).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test void couponSnapshotSurvivesRuleChanges() throws Exception {
        var code="TEST"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);
        db.sql("INSERT INTO promotions VALUES(?,10,true,current_date+2)").param(code).update();
        var body=json.writeValueAsBytes(Map.of("origin",START,"destination",END,"coupon",code));
        var first=mvc.perform(post("/api/v1/quotes").header("Authorization",bearer)
            .contentType("application/json").content(body)).andExpect(status().isOk())
            .andExpect(jsonPath("$.quotes[0].totalCents").value(9000)).andReturn();
        var id=UUID.fromString(json.readTree(first.getResponse().getContentAsByteArray()).at("/quotes/0/id").asText());
        db.sql("UPDATE promotions SET percent=20 WHERE code=?").param(code).update();
        mvc.perform(post("/api/v1/quotes").header("Authorization",bearer)
            .contentType("application/json").content(body)).andExpect(status().isOk())
            .andExpect(jsonPath("$.quotes[0].totalCents").value(8000));
        assertEquals(9000,db.sql("SELECT total_cents FROM quotes WHERE id=?").param(id).query(Integer.class).single());
    }
}
