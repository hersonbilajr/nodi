package mz.nodi;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class IdentityService {
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record Challenge(UUID challengeId, String developmentCode) {}
    record Tokens(String accessToken, String refreshToken, long expiresIn) {}
    record ProfileData(UUID id, String phone, String displayName, List<String> roles) {}
    record Attempt(String phone, String codeHash) {}

    private final JdbcClient db;
    private final JwtEncoder encoder;
    private final OtpDelivery delivery;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    IdentityService(JdbcClient db, JwtEncoder encoder, OtpDelivery delivery) {
        this.delivery=delivery;
        this.db = db;
        this.encoder = encoder;
    }

    @Transactional
    public Challenge request(String phone) {
        var id = UUID.randomUUID();
        var code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        // The unique phone row serialises concurrent sends and invalidates the earlier code.
        int changed = db.sql("""
            INSERT INTO otp_challenges(phone,id,code_hash,expires_at,window_start,sends)
            VALUES(?,?,?,now()+interval '5 minutes',now(),1)
            ON CONFLICT(phone) DO UPDATE SET
              id=excluded.id, code_hash=excluded.code_hash, expires_at=excluded.expires_at,
              attempts=0, consumed=false,
              sends=CASE WHEN otp_challenges.window_start < now()-interval '15 minutes'
                         THEN 1 ELSE otp_challenges.sends+1 END,
              window_start=CASE WHEN otp_challenges.window_start < now()-interval '15 minutes'
                                THEN now() ELSE otp_challenges.window_start END
            WHERE otp_challenges.sends < 3 OR otp_challenges.window_start < now()-interval '15 minutes'
            """).params(phone,id,passwords.encode(code)).update();
        if (changed == 0) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        return new Challenge(id,delivery.deliver(phone,code));
    }

    // Invalid attempts must commit their counter, including the fifth attempt.
    @Transactional(noRollbackFor=ResponseStatusException.class)
    public Tokens verify(UUID id, String code) {
        var row = db.sql("""
            UPDATE otp_challenges SET attempts=attempts+1
            WHERE id=? AND NOT consumed AND attempts<5 AND expires_at>now()
            RETURNING phone,code_hash
            """).param(id).query((r,n) -> new Attempt(r.getString(1),r.getString(2)))
            .optional().orElseThrow(IdentityService::unauthorized);
        if (!passwords.matches(code,row.codeHash())) throw unauthorized();
        db.sql("UPDATE otp_challenges SET consumed=true WHERE id=?").param(id).update();
        UUID user = db.sql("""
            INSERT INTO users(phone) VALUES(?) ON CONFLICT(phone) DO UPDATE SET phone=excluded.phone
            RETURNING id
            """).param(row.phone()).query(UUID.class).single();
        db.sql("INSERT INTO user_roles VALUES(?,'PASSENGER') ON CONFLICT DO NOTHING").param(user).update();
        return issue(user);
    }

    @Transactional
    public Tokens refresh(String refreshToken) {
        UUID user = db.sql("DELETE FROM refresh_sessions WHERE token_hash=? AND expires_at>now() RETURNING user_id")
            .param(digest(refreshToken)).query(UUID.class).optional().orElseThrow(IdentityService::unauthorized);
        return issue(user);
    }

    public void logout(String refreshToken) {
        db.sql("DELETE FROM refresh_sessions WHERE token_hash=?").param(digest(refreshToken)).update();
    }

    public ProfileData profile(UUID user) {
        var roles = roles(user);
        return db.sql("SELECT phone, display_name FROM users WHERE id=?").param(user)
            .query((r,n) -> new ProfileData(user,r.getString(1),r.getString(2),roles))
            .optional().orElseThrow(IdentityService::unauthorized);
    }

    @Transactional
    public ProfileData rename(UUID user, String name) {
        db.sql("UPDATE users SET display_name=? WHERE id=?").params(name.strip(),user).update();
        return profile(user);
    }

    private Tokens issue(UUID user) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("nodi").subject(user.toString()).issuedAt(now)
            .expiresAt(now.plusSeconds(900)).claim("roles",roles(user)).id(UUID.randomUUID().toString()).build();
        var access = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        var refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.sql("INSERT INTO refresh_sessions VALUES(?,?,now()+interval '30 days')")
            .params(digest(refresh),user).update();
        return new Tokens(access.getTokenValue(),refresh,900);
    }

    private List<String> roles(UUID user) {
        return db.sql("SELECT role FROM user_roles WHERE user_id=? ORDER BY role").param(user).query(String.class).list();
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
}
