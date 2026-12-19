package mz.nodi;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReleaseTest extends ApiTest {
    @Test void disabledSmsRejectsRequestsAndStillRequiresIndependentKeys() {
        var env=new MockEnvironment();
        env.setActiveProfiles("production");
        env.setProperty("NODI_SMS_DISABLED","true");
        env.setProperty("JWT_SECRET",Base64.getEncoder().encodeToString(new byte[48]));
        assertThrows(IllegalStateException.class,()->new OtpDelivery(env));
        env.setProperty("DOCUMENT_SECRET",Base64.getEncoder().encodeToString(new byte[32]));
        var delivery=new OtpDelivery(env);
        var error=assertThrows(ResponseStatusException.class,()->delivery.deliver("+258840000000","123456"));
        assertEquals(503,error.getStatusCode().value());
    }

    @Test void deploymentFailsClosed() {
        var env=new MockEnvironment();
        assertThrows(IllegalStateException.class,()->new OtpDelivery(env));
        env.setActiveProfiles("local","production");
        assertThrows(IllegalStateException.class,()->new OtpDelivery(env));
        env.setActiveProfiles("production");
        assertThrows(IllegalStateException.class,()->new OtpDelivery(env));
        assertThrows(IllegalStateException.class,()->new DeploymentMode(db,env));
        env.setProperty("TWILIO_ACCOUNT_SID","AC"+"a".repeat(32));
        env.setProperty("TWILIO_AUTH_TOKEN",UUID.randomUUID().toString());
        env.setProperty("TWILIO_FROM","+258840000000");
        env.setProperty("DOCUMENT_SECRET",Base64.getEncoder().encodeToString(new byte[32]));
        env.setProperty("JWT_SECRET",env.getProperty("DOCUMENT_SECRET"));
        assertThrows(IllegalStateException.class,()->new OtpDelivery(env));
        env.setProperty("JWT_SECRET",Base64.getEncoder().encodeToString(new byte[48]));
        env.setProperty("TWILIO_FROM","NODI");
        var service=new OtpDelivery(env);
        assertThrows(ResponseStatusException.class,()->service.deliver("invalid","123456"));
        var accepted=new OtpDelivery(env,request->{
            assertEquals("api.twilio.com",request.uri().getHost());
            assertEquals("POST",request.method());
            assertTrue(request.headers().firstValue("Authorization").isPresent());
            return 201;
        });
        assertNull(accepted.deliver("+258840000000","123456"));
        var refused=new OtpDelivery(env,request->429);
        assertThrows(ResponseStatusException.class,()->refused.deliver("+258840000000","123456"));
    }

    @Test void restrictMetricsAndRejectPrivateFields() throws Exception {
        String path="/actuator/metrics/nodi.trips.active";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        var tokens=postJson("auth/otp/verify",answer(request()),200);
        mvc.perform(get(path).header("Authorization","Bearer "+tokens.get("accessToken").asText()))
            .andExpect(status().isForbidden());
        db.sql("INSERT INTO user_roles SELECT id,'ADMIN' FROM users WHERE phone=?").param(phone).update();
        var admin=postJson("auth/token/refresh",Map.of("refreshToken",tokens.get("refreshToken").asText()),200);
        mvc.perform(get(path).header("Authorization","Bearer "+admin.get("accessToken").asText())).andExpect(status().isOk());
        var result=mvc.perform(post("/api/v1/auth/otp/request").contentType("application/json")
            .content("{\"phone\":\"private-test-canary\"}")).andExpect(status().isBadRequest()).andReturn();
        assertFalse(result.getResponse().getContentAsString().contains("private-test-canary"));
    }
}
