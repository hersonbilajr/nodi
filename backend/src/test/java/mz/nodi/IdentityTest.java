package mz.nodi;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IdentityTest extends ApiTest {
    @Test void profileAndSessionLifecycle() throws Exception {
        var otp=answer(request());
        var session=postJson("auth/otp/verify",otp,200);
        postJson("auth/otp/verify",otp,401);
        String auth="Bearer "+session.get("accessToken").asText();
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/me").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/drivers/me").header("Authorization",auth)).andExpect(status().isForbidden());
        var result=mvc.perform(patch("/api/v1/me").header("Authorization",auth).contentType("application/json")
            .content("{\"displayName\":\"Herson\"}")).andExpect(status().isOk()).andReturn();
        assertEquals("Herson",json.readTree(result.getResponse().getContentAsString()).get("displayName").asText());
        var old=Map.of("refreshToken",session.get("refreshToken").asText());
        var rotated=postJson("auth/token/refresh",old,200);
        postJson("auth/token/refresh",old,401);
        var fresh=Map.of("refreshToken",rotated.get("refreshToken").asText());
        postJson("auth/logout",fresh,204);
        postJson("auth/token/refresh",fresh,401);
    }
    @Test void refreshReflectsExplicitRoleGrant() throws Exception {
        var session = postJson("auth/otp/verify", answer(request()), 200);
        db.sql("INSERT INTO user_roles SELECT id,'ADMIN' FROM users WHERE phone=?").param(phone).update();
        var rotated = postJson("auth/token/refresh", Map.of("refreshToken",session.get("refreshToken").asText()),200);
        mvc.perform(get("/api/v1/admin/me").header("Authorization","Bearer "+rotated.get("accessToken").asText()))
            .andExpect(status().isOk());
    }

    @Test void concurrentVerificationHasOneWinner() throws Exception {
        var otp = json.writeValueAsBytes(answer(request()));
        var start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Integer> verify = () -> {
            start.await();
            return mvc.perform(post("/api/v1/auth/otp/verify").contentType("application/json").content(otp))
                .andReturn().getResponse().getStatus();
        };
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(verify);
            var second = pool.submit(verify);
            start.countDown();
            assertEquals(Set.of(200,401),Set.of(first.get(),second.get()));
        }
    }

    @Test void lockAfterFiveFailures() throws Exception {
        var otp=answer(request());
        String wrong=otp.get("code").equals("000000")?"111111":"000000";
        for(int i=0;i<5;i++) postJson("auth/otp/verify",Map.of("challengeId",otp.get("challengeId"),"code",wrong),401);
        postJson("auth/otp/verify",otp,401);
    }
    @Test void replacementExpiryAndSendLimit() throws Exception {
        var first=answer(request());
        var second=answer(request());
        postJson("auth/otp/verify",first,401);
        db.sql("UPDATE otp_challenges SET expires_at=now()-interval '1 second' WHERE phone=?").param(phone).update();
        postJson("auth/otp/verify",second,401);
        request();
        postJson("auth/otp/request",Map.of("phone",phone),429);
    }
}
