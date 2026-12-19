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

    private String pair(Account driver) throws Exception {
        ping(driver,32.55);
        String id=book().get("id").asText();
        dispatch.dispatch();
        call(driver,post(reply(offer(driver),"accept")),null,200);
        return "/api/v1/live/"+id;
    }

    private JsonNode act(Account account,String path,String command,int expected) throws Exception {
        return call(account,post(path+"/commands"),Map.of("nonce",UUID.randomUUID(),"action",command),expected);
    }

    @Test void stateSequenceAndReplay() throws Exception {
        var driver=login("STANDARD");
        String path=pair(driver);
        call(login(null),get(path),null,404);
        act(rider,path,"DRIVER_ARRIVING",403);
        act(driver,path,"IN_PROGRESS",409);
        long cursor=act(driver,path,"DRIVER_ARRIVING",200).get("eventId").asLong();
        act(driver,path,"ARRIVED",200);
        act(driver,path,"IN_PROGRESS",200);
        act(rider,path,"CANCELLED",409);
        act(driver,path,"COMPLETED",200);
        var result=call(rider,get(path+"?after="+cursor),null,200);
        assertTrue(result.get("phone").isNull());
        List<String> statuses=new ArrayList<>();
        result.get("events").forEach(e->statuses.add(e.get("status").asText()));
        assertEquals(List.of("ARRIVED","IN_PROGRESS","COMPLETED"),statuses);
        assertTrue(call(rider,get(trips+"/current"),null,200).isEmpty());
        act(driver,path,"ARRIVED",409);
    }

    @Test void cancellationIsIdempotent() throws Exception {
        var driver=login("STANDARD");
        var path=pair(driver);
        act(driver,path,"DRIVER_ARRIVING",200);
        call(rider,post(path+"/commands"),Map.of("nonce",UUID.randomUUID(),"action","CANCELLED","expectedFee",0),409);
        var data=Map.of("nonce",UUID.randomUUID(),"action","CANCELLED","expectedFee",2000);
        var one=call(rider,post(path+"/commands"),data,200);
        assertEquals(2000,one.get("cancellationCents").asInt());
        assertEquals(one,call(rider,post(path+"/commands"),data,200));
        act(rider,path,"CANCELLED",409);
        assertEquals(1,db.sql("SELECT count(*) FROM trip_events WHERE actor=? AND status='CANCELLED'")
            .param(rider.id()).query(Integer.class).single());
        assertTrue(call(driver,get("/api/v1/drivers/me/dispatch"),null,200).get("trip").isNull());
    }

    @Test void locationChatShareAndSos() throws Exception {
        var driver=login("STANDARD");
        var path=pair(driver);
        var id=path.substring(path.lastIndexOf('/')+1);
        String tracking="/api/v1/drivers/me/trips/"+id+"/location";
        var position=Map.of("lat",-25.96,"lon",32.565,"observedAt",Instant.now());
        call(driver,put(tracking),position,204);
        call(driver,put(tracking),position,204);
        var share=call(rider,post(path+"/share"),null,200);
        var payload=json.writeValueAsBytes(share);
        mvc.perform(post("/api/v1/shared").contentType("application/json").content(payload))
           .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.location.etaSeconds").value(55));
        call(rider,delete(path+"/share"),null,204);
        mvc.perform(post("/api/v1/shared").contentType("application/json").content(payload)).andExpect(status().isNotFound());
        var data=Map.of("nonce",UUID.randomUUID(),"action","CHAT","message","Estou à porta");
        var chat=call(driver,post(path+"/commands"),data,200);
        assertEquals(chat,call(driver,post(path+"/commands"),data,200));
        var result=call(rider,get(path),null,200);
        assertEquals(5,result.get("events").size());
        assertEquals("Estou à porta",result.at("/events/4/message").asText());
        assertFalse(result.get("phone").isNull());
        var event=act(rider,path,"SOS",200).get("eventId").asLong();
        call(rider,get("/api/v1/admin/sos"),null,403);
        db.sql("INSERT INTO user_roles VALUES (?,'ADMIN')").param(driver.id()).update();
        var admin=new Account(driver.id(),"Bearer "+postJson("auth/otp/verify",answer(request()),200).get("accessToken").asText());
        assertEquals(event,call(admin,get("/api/v1/admin/sos"),null,200).at("/items/0/id").asLong());
        call(admin,post("/api/v1/admin/sos/"+event+"/ack"),null,204);
        assertNotEquals(event,call(admin,get("/api/v1/admin/sos"),null,200).at("/items/0/id").asLong());
    }

    private String finish(Account driver) throws Exception {
        var path=pair(driver);
        for(String state:List.of("DRIVER_ARRIVING","ARRIVED","IN_PROGRESS","COMPLETED"))
            act(driver,path,state,200);
        return path.replace("/live/","/history/");
    }

    @Test void cashAndRatingsAreScoped() throws Exception {
        var driver=login("STANDARD");
        var path=finish(driver);
        var other=login(null);
        var cash=Map.of("method","CASH");
        call(other,post(path+"/payment"),cash,404);
        call(driver,post(path+"/payment"),cash,403);
        call(rider,post(path+"/payment"),cash,200);
        call(rider,post(path+"/cash"),null,403);
        for(int i=0;i<2;i++) call(driver,post(path+"/cash"),null,200);
        var wallet=call(driver,get("/api/v1/drivers/me/wallet"),null,200);
        assertEquals(-2700,wallet.at("/cash/balance").asInt());
        assertEquals(15300,wallet.at("/cash/net").asInt());
        for(var account:List.of(rider,driver)) {
            call(account,post(path+"/rating"),Map.of("stars",6),400);
            call(account,post(path+"/rating"),Map.of("stars",4),200);
            call(account,post(path+"/rating"),Map.of("stars",3),409);
        }
        assertTrue(call(other,get("/api/v1/history"),null,200).get("items").isEmpty());
        assertEquals(4,call(rider,get("/api/v1/history"),null,200).at("/items/0/stars").asInt());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"MPESA","EMOLA"})
    void simulatedReceiptIsBoundToPayment(String method) throws Exception {
        var driver=login("STANDARD");
        var path=finish(driver);
        var payment=call(rider,post(path+"/payment"),Map.of("method",method),200);
        call(rider,post(path+"/checkout"),Map.of(),503);
        call(rider,post(path+"/payment"),Map.of("method","CASH"),409);
        var ref=payment.get("reference").asText();
        call(rider,post(path+"/simulate"),Map.of("reference",ref,"method",method,"gross",1),409);
        var data=Map.of("reference",ref,"method",method,"gross",18000);
        call(driver,post(path+"/simulate"),data,403);
        for(int i=0;i<2;i++) call(rider,post(path+"/simulate"),data,200);
        var wallet=call(driver,get("/api/v1/drivers/me/wallet"),null,200);
        assertEquals(15300,wallet.at("/simulation/balance").asInt());
        assertFalse(wallet.has("cash"));
    }

    private Account administrator() throws Exception {
        var user=login(null);
        db.sql("INSERT INTO user_roles VALUES (?,'ADMIN')").param(user.id()).update();
        return new Account(user.id(),"Bearer "+postJson("auth/otp/verify",answer(request()),200).get("accessToken").asText());
    }

    @Test void mobileSettlementCreatesOneRealCreditOnlyAfterConfirmation() throws Exception {
        var driver=login("STANDARD");
        var path=finish(driver);
        var trip=UUID.fromString(path.substring(path.lastIndexOf('/')+1));
        db.sql("""
            INSERT INTO payments(trip_id,method,gross,commission,sandbox,provider_id,checkout_url)
            VALUES (?, 'EMOLA',18000,2700,false,?, 'https://paysuite.tech/checkout/demo')
            """).params(trip,UUID.randomUUID().toString()).update();
        assertFalse(call(driver,get("/api/v1/drivers/me/wallet"),null,200).has("cash"));
        call(driver,post(path+"/cash"),null,409);
        var sql="UPDATE payments SET paid_at=now(),provider_receipt=? WHERE trip_id=? AND paid_at IS NULL";
        String receipt=UUID.randomUUID().toString();
        assertEquals(1,db.sql(sql).params(receipt,trip).update());
        assertEquals(0,db.sql(sql).params(receipt,trip).update());
        var wallet=call(driver,get("/api/v1/drivers/me/wallet"),null,200);
        assertEquals(15300,wallet.at("/cash/balance").asLong());
        assertEquals(0,wallet.at("/cash/cash").asLong());
    }

    @Test void documentsAndDecisionsRequireIndependentAdmin() throws Exception {
        var admin=administrator();
        var request=multipart("/api/v1/application");
        var image=new java.awt.image.BufferedImage(30,30,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image,"jpeg",bytes);
        for(String kind:List.of("BI","LICENCE","REGISTRATION","PHOTO"))
            request.file(kind,bytes.toByteArray());
        request.param("plate",UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT));
        request.param("category","STANDARD");
        call(rider,request,null,200);
        var revision=db.sql("SELECT revision FROM vehicles WHERE owner_id=?").param(rider.id()).query(UUID.class).single();
        String path="/api/v1/admin/applications/"+revision;
        call(rider,get(path+"/BI"),null,403);
        var decision=Map.of("approve",true,"reason","Teste");
        call(rider,post(path),decision,403);
        mvc.perform(get(path+"/BI").header("Authorization",admin.bearer()))
            .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store"));
        call(admin,post(path),decision,200);
        call(admin,post(path),decision,409);
        call(admin,get(path+"/BI"),null,404);
        assertTrue(db.sql("SELECT approved FROM drivers WHERE user_id=?").param(rider.id()).query(Boolean.class).single());
    }

    @Test void adminOperationsAreScoped() throws Exception {
        var admin=administrator();
        var driver=login("STANDARD");
        var path=finish(driver);
        call(rider,get("/api/v1/admin/summary"),null,403);
        var message=Map.of("message","Objecto esquecido");
        call(login(null),post(path+"/report"),message,404);
        call(rider,post(path+"/report"),message,200);
        var id=db.sql("SELECT id FROM reports WHERE author=?").param(rider.id()).query(UUID.class).single();
        var resolution=Map.of("resolution","Devolvido");
        var target="/api/v1/admin/reports/"+id;
        call(rider,post(target),resolution,403);
        call(admin,post(target),resolution,200);
        call(admin,post(target),resolution,409);
        assertEquals(7,call(admin,get("/api/v1/admin/summary"),null,200).get("daily").size());
    }
}
