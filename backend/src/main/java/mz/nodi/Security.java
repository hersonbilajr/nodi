package mz.nodi;

import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class Security {
    @Bean SecretKey signingKey(@Value("${JWT_SECRET}") String encoded) {
        byte[] key = Base64.getDecoder().decode(encoded);
        if (key.length < 32) throw new IllegalArgumentException("JWT_SECRET requires 32 random bytes");
        return new SecretKeySpec(key, "HmacSHA256");
    }
    @Bean JwtEncoder encoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }
    @Bean JwtDecoder decoder(SecretKey key) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("nodi"));
        return decoder;
    }
    @Bean SecurityFilterChain api(HttpSecurity http, @Value("${NODI_SMS_DISABLED:false}") boolean smsDisabled) throws Exception {
        var roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return http.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> {
                if(smsDisabled) a.requestMatchers("/api/v1/auth/otp/**").denyAll();
                a.requestMatchers("/api/v1/auth/**","/api/v1/shared","/actuator/health","/error").permitAll()
                .requestMatchers("/actuator/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/trips/**").hasRole("PASSENGER")
                .requestMatchers("/api/v1/drivers/**").hasRole("DRIVER")
                .anyRequest().authenticated();
            })
            .oauth2ResourceServer(s -> s.jwt(j -> j.jwtAuthenticationConverter(converter))).build();
    }
}
