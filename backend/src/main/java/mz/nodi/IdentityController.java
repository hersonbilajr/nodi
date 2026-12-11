package mz.nodi;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class IdentityController {
    record Phone(@NotNull @Pattern(regexp="\\+[1-9][0-9]{7,14}") String phone) {}
    record Verify(@NotNull UUID challengeId, @NotNull @Pattern(regexp="[0-9]{6}") String code) {}
    record Refresh(@NotNull @Pattern(regexp="[A-Za-z0-9_-]{43}") String refreshToken) {}
    record Name(@NotBlank @Size(max=80) String displayName) {}

    private final IdentityService service;
    IdentityController(IdentityService service) { this.service = service; }

    @PostMapping("/auth/otp/request")
    IdentityService.Challenge request(@RequestBody @Valid Phone input) {
        return service.request(input.phone());
    }

    @PostMapping("/auth/otp/verify")
    IdentityService.Tokens verify(@RequestBody @Valid Verify input) {
        return service.verify(input.challengeId(),input.code());
    }

    @PostMapping("/auth/token/refresh")
    IdentityService.Tokens refresh(@RequestBody @Valid Refresh input) {
        return service.refresh(input.refreshToken());
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestBody @Valid Refresh input) { service.logout(input.refreshToken()); }

    @GetMapping({"/me","/admin/me","/drivers/me"})
    IdentityService.ProfileData profile(@AuthenticationPrincipal Jwt jwt) {
        return service.profile(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping("/me")
    IdentityService.ProfileData rename(@AuthenticationPrincipal Jwt jwt, @RequestBody @Valid Name input) {
        return service.rename(UUID.fromString(jwt.getSubject()),input.displayName());
    }
}
