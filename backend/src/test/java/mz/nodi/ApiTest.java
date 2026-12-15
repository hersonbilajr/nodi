package mz.nodi;

import java.util.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
abstract class ApiTest {
    static PostgreSQLContainer<?> postgres;
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry props) {
        props.add("nodi.relay",()->false);
        // A dedicated disposable PostgreSQL/PostGIS instance can also run the suite locally.
        if (System.getenv("NODI_TEST_DB") == null) {
            postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgis/postgis:16-3.4")
                .asCompatibleSubstituteFor("postgres")).withUsername("nodi");
            postgres.start();
            props.add("DATABASE_URL", postgres::getJdbcUrl);
            props.add("POSTGRES_PASSWORD", postgres::getPassword);
        } else {
            props.add("DATABASE_URL", () -> System.getenv("NODI_TEST_DB"));
            props.add("POSTGRES_PASSWORD", () -> System.getenv("NODI_TEST_PASSWORD"));
        }
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        props.add("JWT_SECRET", () -> Base64.getEncoder().encodeToString(bytes));
    }
    @AfterAll static void stop() { if(postgres != null) postgres.stop(); }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient db;
    String phone;

    @BeforeEach void uniquePhone() { phone="+258"+String.format("%09d",new java.security.SecureRandom().nextInt(1_000_000_000)); }

    JsonNode postJson(String path, Object body, int expected) throws Exception {
        String content=mvc.perform(post("/api/v1/"+path).contentType("application/json")
                .content(json.writeValueAsBytes(body))).andExpect(status().is(expected))
                .andReturn().getResponse().getContentAsString();
        return content.isEmpty()?json.nullNode():json.readTree(content);
    }
    JsonNode request() throws Exception { return postJson("auth/otp/request",Map.of("phone",phone),200); }
    Map<String,String> answer(JsonNode challenge) {
        return Map.of("challengeId",challenge.get("challengeId").asText(),"code",challenge.get("developmentCode").asText());
    }
}
