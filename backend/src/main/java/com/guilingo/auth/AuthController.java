package com.guilingo.auth;

import com.guilingo.common.ApiSuccess;
import com.guilingo.common.Ids;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/api/v1/auth/register")
    public ApiSuccess<AuthService.AuthSession> register(@Valid @RequestBody CredentialsRequest request) {
        return ok(auth.register(request.username(), request.password()));
    }

    @PostMapping("/api/v1/auth/login")
    public ApiSuccess<AuthService.AuthSession> login(@Valid @RequestBody CredentialsRequest request) {
        return ok(auth.login(request.username(), request.password()));
    }

    @GetMapping("/api/v1/auth/me")
    public ApiSuccess<Map<String, AuthService.PublicUser>> me(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return ok(Map.of("user", auth.me(bearer(authorization))));
    }

    @PatchMapping("/api/v1/auth/me")
    public ApiSuccess<Map<String, AuthService.PublicUser>> changePassword(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody PasswordChangeRequest request
    ) {
        return ok(Map.of("user", auth.changePassword(bearer(authorization), request.currentPassword(), request.password())));
    }

    @DeleteMapping("/api/v1/auth/me")
    public ApiSuccess<Map<String, Boolean>> deleteAccount(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody PasswordConfirmRequest request
    ) {
        auth.deleteAccount(bearer(authorization), request.password());
        return ok(Map.of("deleted", true));
    }

    @PostMapping("/api/v1/auth/logout")
    public ApiSuccess<Map<String, Boolean>> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        auth.logout(bearer(authorization));
        return ok(Map.of("loggedOut", true));
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return null;
        }
        return authorization.substring("Bearer ".length()).trim();
    }

    private <T> ApiSuccess<T> ok(T data) {
        return new ApiSuccess<>(Ids.requestId(), data, List.of());
    }

    public record CredentialsRequest(
            @NotBlank @Pattern(regexp = "^[\\p{L}\\p{N}_]{2,20}$", message = "用户名需要是 2 到 20 位字母、数字或下划线") String username,
            @NotBlank @Size(min = 8, max = 64, message = "密码至少 8 位") String password
    ) {
    }

    public record PasswordChangeRequest(
            @NotBlank(message = "请填写当前密码") String currentPassword,
            @NotBlank @Size(min = 8, max = 64, message = "密码至少 8 位") String password
    ) {
    }

    public record PasswordConfirmRequest(
            @NotBlank(message = "请填写密码") String password
    ) {
    }
}
