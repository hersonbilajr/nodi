package mz.nodi.push;

import java.util.*;
import java.nio.file.Path;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.*;
import java.net.URI;
import java.net.http.*;
import com.fasterxml.jackson.databind.*;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/devices")
public class Push {
    private final JdbcClient db;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String project, email;
    private final PrivateKey key;
    private String bearer;
    private Instant refresh=Instant.EPOCH;

    Push(JdbcClient db,ObjectMapper json,@Value("${FCM_CREDENTIALS:}") String file) throws Exception {
        this.db=db;
        this.json=json;
        if (file.isBlank()) {
            project=email=null;
            key=null;
            return;
        }
        JsonNode credentials=json.readTree(Path.of(file).toFile());
        project=credentials.required("project_id").asText();
        email=credentials.required("client_email").asText();
        String pem=credentials.required("private_key").asText().replace("-----BEGIN PRIVATE KEY-----","")
            .replace("-----END PRIVATE KEY-----","");
        key=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(pem)));
    }

    record Device(@NotBlank @Size(min=20,max=1024) String token) {}
    @PutMapping
    public Map<String,Boolean> register(Principal user,@RequestBody @Valid Device device) {
        if (key!=null) db.sql("""
            INSERT INTO push_devices(token,owner_id) VALUES(?,?)
            ON CONFLICT(token) DO UPDATE SET owner_id=excluded.owner_id,registered=now()
            """).params(device.token(),UUID.fromString(user.getName())).update();
        return Map.of("enabled",key!=null);
    }
    @DeleteMapping
    public void remove(Principal user,@RequestBody @Valid Device device) {
        db.sql("DELETE FROM push_devices WHERE token=? AND owner_id=?")
            .params(device.token(),UUID.fromString(user.getName())).update();
    }

    private String access() throws Exception {
        Instant now=Instant.now();
        if (now.isBefore(refresh)) return bearer;
        String url="https://oauth2.googleapis.com/token";
        var claims=new JWTClaimsSet.Builder().issuer(email).audience(url)
            .claim("scope","https://www.googleapis.com/auth/firebase.messaging")
            .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(3600))).build();
        var jwt=new SignedJWT(new JWSHeader(JWSAlgorithm.RS256),claims);
        jwt.sign(new RSASSASigner(key));
        var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
            .header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion="+jwt.serialize())).build();
        var response=http.send(request,HttpResponse.BodyHandlers.ofString());
        if (response.statusCode()!=200) throw new GeneralSecurityException();
        bearer=json.readTree(response.body()).required("access_token").asText();
        refresh=now.plusSeconds(3300);
        return bearer;
    }

    record Job(long id,String token,UUID offerId,Instant expires) {}
    @Scheduled(fixedDelay=1000,scheduler="pushScheduler")
    public void deliver() {
        if (key==null) return;
        db.sql("DELETE FROM push_jobs WHERE expires<=now() OR attempts>=4").update();
        // Lease one job at a time so network calls never hold database locks.
        for(int i=0;i<25;i++) {
            var next=db.sql("""
                UPDATE push_jobs SET attempts=attempts+1,available=now()+interval '12 seconds'
                WHERE id=(SELECT j.id FROM push_jobs j JOIN push_devices d
                  ON j.token=d.token AND j.owner_id=d.owner_id LEFT JOIN trip_offers o ON o.id=j.offer_id
                  WHERE available<=now() AND expires>now() AND attempts<4
                  AND (j.offer_id IS NULL OR o.status='PENDING')
                  ORDER BY j.offer_id NULLS LAST,j.id LIMIT 1 FOR UPDATE OF j SKIP LOCKED)
                RETURNING id,token,offer_id,expires
                """).query(Job.class).optional();
            if(next.isEmpty()) return;
            var job=next.get();
            try {
                String auth=access();
                long ttl=Duration.between(Instant.now(),job.expires()).toSeconds();
                if(ttl<1) continue;
                var message=Map.of("token",job.token(),"android",Map.of("ttl",ttl+"s","priority","HIGH"),
                    "notification",Map.of("title","NODI","body",job.offerId()==null?
                    "Consulta a actualização da viagem.":"Abre a aplicação para verificar a oferta."));
                var req=HttpRequest.newBuilder(URI.create("https://fcm.googleapis.com/v1/projects/"+project+"/messages:send"))
                    .timeout(Duration.ofSeconds(5)).header("Authorization","Bearer "+auth).header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("message",message)))).build();
                var response=http.send(req,HttpResponse.BodyHandlers.ofString());
                if(response.statusCode()==200) db.sql("DELETE FROM push_jobs WHERE id=?").param(job.id()).update();
                else if(response.statusCode()==401) refresh=Instant.EPOCH;
                else if(response.statusCode()==404 && response.body().contains("UNREGISTERED"))
                    db.sql("DELETE FROM push_devices WHERE token=?").param(job.token()).update();
            } catch(Exception e) {
                if(e instanceof InterruptedException) Thread.currentThread().interrupt();
                org.slf4j.LoggerFactory.getLogger(Push.class).warn("FCM delivery deferred for job {}",job.id());
                return;
            }
        }
    }
}
