package mz.nodi;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import mz.nodi.matching.Dispatch;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MatchingTest extends ApiTest {
    static GenericContainer<?> redis;
    static HttpServer osrm;
    @Autowired Dispatch dispatch;
    @Autowired StringRedisTemplate cache;
    record Account(UUID id,String bearer) {}
    Account rider;
    UUID quote;
    final String location="/api/v1/drivers/me/location";
    final String trips="/api/v1/trips";

    @DynamicPropertySource static void services(DynamicPropertyRegistry props) throws Exception {
        if (System.getenv("NODI_TEST_REDIS_PORT")==null) {
            redis=new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
            redis.start();
            props.add("spring.data.redis.host",redis::getHost);
            props.add("spring.data.redis.port",()->redis.getMappedPort(6379));
        } else props.add("spring.data.redis.port",()->System.getenv("NODI_TEST_REDIS_PORT"));
        props.add("MATCH_AUTOMATIC",()->false);
        osrm=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        osrm.createContext("/table/v1/driving/",exchange->{
            try (exchange) {
                var times=new StringJoiner(",","{\"durations\":[","]}");
                for (String p:exchange.getRequestURI().getPath().split(";"))
                    times.add(p.contains("32.56")?"[55]":"[160]");
                byte[] bytes=times.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type","application/json");
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        osrm.start();
        props.add("OSRM_URL",()->"http://127.0.0.1:"+osrm.getAddress().getPort());
    }
    @AfterAll static void shutdown() { osrm.stop(0); if(redis!=null) redis.stop(); }

    Account login(String category) throws Exception {
        uniquePhone();
        var id=db.sql("INSERT INTO users(phone) VALUES (?) RETURNING id").param(phone).query(UUID.class).single();
        if (category!=null) {
            db.sql("INSERT INTO user_roles VALUES (?,'DRIVER')").param(id).update();
            db.sql("INSERT INTO drivers(user_id,category,approved) VALUES (?,?,true)").params(id,category).update();
        }
        return new Account(id,"Bearer "+postJson("auth/otp/verify",answer(request()),200).get("accessToken").asText());
    }

    @BeforeEach void setup() throws Exception {
        rider=login(null);
        quote=UUID.randomUUID();
        db.sql("""
            INSERT INTO quotes SELECT ?,?,id,to_jsonb(f),ST_SetSRID(ST_MakePoint(32.55,-25.95),4326),
            ST_SetSRID(ST_MakePoint(32.46,-25.96),4326),5000,1200,18000,now()+interval '5 minutes'
            FROM fares f WHERE category='STANDARD' LIMIT 1
            """).params(quote,rider.id()).update();
    }
    @AfterEach void clean() {
        db.sql("UPDATE trips SET status='CANCELLED' WHERE passenger_id=?").param(rider.id()).update();
        for (String category:List.of("STANDARD","MOTO"))
            cache.delete(List.of("nodi:{"+category+"}:geo","nodi:{"+category+"}:seen"));
    }
    JsonNode call(Account who,MockHttpServletRequestBuilder req,Object data,int code) throws Exception {
        if (data!=null) req.contentType("application/json").content(json.writeValueAsBytes(data));
        var bytes=mvc.perform(req.header("Authorization",who.bearer())).andExpect(status().is(code))
            .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(bytes);
    }
    JsonNode book() throws Exception {
        return call(rider,post(trips),Map.of("quoteId",quote,"requestKey",quote),200);
    }
    void ping(Account a,double lon) throws Exception {
        call(a,put(location),Map.of("lon",lon,"lat",-25.95,"observedAt",Instant.now()),204);
    }
    String offer(Account a) throws Exception {
        return call(a,get("/api/v1/drivers/me/dispatch"),null,200).at("/offer/id").asText();
    }
    String reply(String id,String action) { return "/api/v1/drivers/me/offers/"+id+"/"+action; }

    @Test void concurrentRequestsAndOwnership() throws Exception {
        try (var threads=Executors.newVirtualThreadPerTaskExecutor()) {
            var first=threads.submit(this::book);
            var second=threads.submit(this::book);
            String id=first.get().get("id").asText();
            assertEquals(id,second.get().get("id").asText());
            assertEquals(1,db.sql("SELECT count(*) FROM trips WHERE passenger_id=?").param(rider.id()).query(Integer.class).single());
            call(rider,post(trips),Map.of("quoteId",UUID.randomUUID(),"requestKey",quote),409);
            call(rider,post(trips),Map.of("quoteId",quote,"requestKey",UUID.randomUUID()),409);
            call(login(null),get(trips+"/"+id),null,404);
            call(rider,get("/api/v1/drivers/me/dispatch"),null,403);
            db.sql("UPDATE quotes SET expires_at=now() WHERE id=?").param(quote).update();
            assertEquals(id,book().get("id").asText());
        }
    }

    @Test void cascadesByRoadTimeAndReservesExactlyOneDriver() throws Exception {
        var near=login("STANDARD");
        var fast=login("STANDARD");
        var last=login("STANDARD");
        ping(near,32.551); ping(fast,32.565); ping(last,32.57);
        db.sql("UPDATE drivers SET rating=3 WHERE user_id=?").param(last.id()).update();
        book();
        dispatch.dispatch();
        var first=offer(fast);
        assertFalse(first.isEmpty());
        assertTrue(offer(near).isEmpty());
        call(near,post(reply(first,"accept")),null,404);
        call(fast,post(reply(first,"decline")),null,200);
        dispatch.dispatch();
        var second=offer(near);
        assertFalse(second.isEmpty());
        db.sql("UPDATE trip_offers SET expires_at=now() WHERE id=?").param(UUID.fromString(second)).update();
        call(near,post(reply(second,"accept")),null,409);
        dispatch.dispatch();
        var third=offer(last);
        assertFalse(third.isEmpty());
        for(int i=0;i<2;i++) call(last,post(reply(third,"accept")),null,200);
        assertEquals("ACCEPTED",book().get("status").asText());
        assertEquals(1,db.sql("SELECT accepted FROM drivers WHERE user_id=?").param(last.id()).query(Integer.class).single());
    }

    @Test void excludesStaleOfflineWrongCategoryAndOutOfRange() throws Exception {
        var stale=login("STANDARD");
        var offline=login("STANDARD");
        ping(stale,32.55); ping(offline,32.55);
        call(offline,delete(location),null,204);
        ping(login("MOTO"),32.55);
        ping(login("STANDARD"),32.7);
        call(stale,put(location),Map.of("lon",32.55,"lat",-25.95,"observedAt",Instant.now().minusSeconds(25)),422);
        cache.opsForZSet().add("nodi:{STANDARD}:seen",stale.id().toString(),System.currentTimeMillis()-21000);
        book();
        dispatch.dispatch();
        assertEquals(0,db.sql("SELECT count(*) FROM trip_offers o JOIN trips t ON t.id=o.trip_id WHERE passenger_id=?")
            .param(rider.id()).query(Integer.class).single());
        db.sql("UPDATE trips SET created_at=now()-interval '61 seconds' WHERE passenger_id=?").param(rider.id()).update();
        dispatch.dispatch();
        assertEquals("CANCELLED",book().get("status").asText());
    }
}
