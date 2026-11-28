package com.guilingo.auth;

import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.trip.SavedTripRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Map;

@Service
public class AuthService {
    private static final int SESSION_DAYS = 7;
    private final UserRepository users;
    private final SessionRepository sessions;
    private final SavedTripRepository savedTrips;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(UserRepository users, SessionRepository sessions, SavedTripRepository savedTrips) {
        this.users = users;
        this.sessions = sessions;
        this.savedTrips = savedTrips;
    }

    @Transactional
    public AuthSession register(String username, String password) {
        String normalized = username.trim().toLowerCase();
        if (users.findByUsername(normalized).isPresent()) {
            throw new ApiException(409, "USERNAME_TAKEN", "这个用户名已经注册", false, Map.of(
                    "fields", java.util.List.of(Map.of("path", "username", "message", "这个用户名已经注册"))
            ));
        }
        UserEntity user = new UserEntity();
        user.setId(Ids.id("user"));
        user.setUsername(normalized);
        user.setPasswordHash(encoder.encode(password));
        user.setCreatedAt(Ids.now());
        users.save(user);
        return session(user);
    }

    @Transactional
    public AuthSession login(String username, String password) {
        UserEntity user = users.findByUsername(username.trim().toLowerCase()).orElse(null);
        if (user == null || !encoder.matches(password, user.getPasswordHash())) {
            throw new ApiException(401, "INVALID_CREDENTIALS", "用户名或密码不正确", false, null);
        }
        return session(user);
    }

    @Transactional
    public PublicUser me(String token) {
        return publicUser(requireUser(token));
    }

    @Transactional
    public PublicUser changePassword(String token, String currentPassword, String newPassword) {
        UserEntity user = requireUser(token);
        if (currentPassword == null || !encoder.matches(currentPassword, user.getPasswordHash())) {
            throw new ApiException(401, "INVALID_CREDENTIALS", "用户名或密码不正确", false, null);
        }
        user.setPasswordHash(encoder.encode(newPassword));
        users.save(user);
        return publicUser(user);
    }

    @Transactional
    public void deleteAccount(String token, String password) {
        UserEntity user = requireUser(token);
        if (password == null || !encoder.matches(password, user.getPasswordHash())) {
            throw new ApiException(401, "INVALID_CREDENTIALS", "用户名或密码不正确", false, null);
        }
        savedTrips.deleteByUserId(user.getId());
        sessions.deleteByUserId(user.getId());
        users.delete(user);
    }

    @Transactional
    public void logout(String token) {
        if (token == null || token.isBlank()) {
            throw unauthorized();
        }
        sessions.deleteById(hash(token));
    }

    public UserEntity requireUserFromHeader(String authorization) {
        return requireUser(bearer(authorization));
    }

    public UserEntity requireUser(String token) {
        if (token == null || token.isBlank()) {
            throw unauthorized();
        }
        SessionEntity session = sessions.findById(hash(token)).orElseThrow(this::unauthorized);
        if (OffsetDateTime.parse(session.getExpiresAt()).toInstant().toEpochMilli() <= System.currentTimeMillis()) {
            sessions.delete(session);
            throw unauthorized();
        }
        return users.findById(session.getUserId()).orElseThrow(this::unauthorized);
    }

    private AuthSession session(UserEntity user) {
        String token = Ids.token();
        SessionEntity session = new SessionEntity();
        session.setTokenHash(hash(token));
        session.setUserId(user.getId());
        session.setExpiresAt(OffsetDateTime.parse(Ids.now()).plusDays(SESSION_DAYS).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")));
        sessions.save(session);
        return new AuthSession(token, publicUser(user));
    }

    private PublicUser publicUser(UserEntity user) {
        return new PublicUser(user.getId(), user.getUsername(), user.getCreatedAt());
    }

    private ApiException unauthorized() {
        return new ApiException(401, "UNAUTHORIZED", "请先登录", false, null);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return null;
        }
        return authorization.substring("Bearer ".length()).trim();
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record PublicUser(String id, String username, String createdAt) {
    }

    public record AuthSession(String token, PublicUser user) {
    }
}
