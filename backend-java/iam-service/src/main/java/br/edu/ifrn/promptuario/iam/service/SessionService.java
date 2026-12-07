package br.edu.ifrn.promptuario.iam.service;

import br.edu.ifrn.promptuario.iam.config.JwtProperties;
import br.edu.ifrn.promptuario.iam.exception.BadCredentialsException;
import br.edu.ifrn.promptuario.iam.model.SessionStatus;
import br.edu.ifrn.promptuario.iam.model.User;
import br.edu.ifrn.promptuario.iam.model.UserSession;
import br.edu.ifrn.promptuario.iam.repository.UserSessionRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class SessionService {
    public static final String REQUEST_ATTRIBUTE = SessionService.class.getName() + ".sessionId";
    public static final String ACTIVE_SESSION_KEY_PREFIX = "session:active:";

    private final UserSessionRepository repository;
    private final StringRedisTemplate redisTemplate;
    private final JwtProperties jwtProperties;

    public SessionService(UserSessionRepository repository, StringRedisTemplate redisTemplate,
                          JwtProperties jwtProperties) {
        this.repository = repository;
        this.redisTemplate = redisTemplate;
        this.jwtProperties = jwtProperties;
    }

    @Transactional
    public UserSession create(User user) {
        Instant expiresAt = Instant.now().plus(jwtProperties.getRefreshTokenExpirationDays(), ChronoUnit.DAYS);
        HttpServletRequest request = currentRequest();
        UserSession session = repository.save(new UserSession(
                user,
                expiresAt,
                request == null ? null : clientIp(request),
                request == null ? null : truncate(request.getHeader("User-Agent"), 512)
        ));
        cacheActive(session);
        return session;
    }

    @Transactional
    public UserSession requireActive(String sessionId, String userId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new BadCredentialsException("Sessão ausente ou inválida");
        }
        UserSession session = repository.findById(sessionId)
                .filter(candidate -> candidate.getUser().getId().equals(userId))
                .orElseThrow(() -> new BadCredentialsException("Sessão ausente ou inválida"));
        if (session.getStatus() != SessionStatus.ACTIVE) {
            throw new BadCredentialsException("Sessão encerrada ou revogada");
        }
        Instant now = Instant.now();
        if (!session.getExpiresAt().isAfter(now)) {
            close(session, SessionStatus.EXPIRED, "TOKEN_EXPIRED", now);
            throw new BadCredentialsException("Sessão expirada");
        }
        session.setLastActivityAt(now);
        cacheActive(session);
        return session;
    }

    @Transactional
    public void touch(String sessionId, String userId) {
        if (sessionId == null || sessionId.isBlank()) return;
        repository.findById(sessionId)
                .filter(session -> session.getUser().getId().equals(userId))
                .filter(session -> session.getStatus() == SessionStatus.ACTIVE)
                .ifPresent(session -> {
                    Instant now = Instant.now();
                    if (session.getExpiresAt().isAfter(now)) {
                        session.setLastActivityAt(now);
                        cacheActive(session);
                    } else {
                        close(session, SessionStatus.EXPIRED, "TOKEN_EXPIRED", now);
                    }
                });
    }

    @Transactional
    public UserSession end(String sessionId, String userId, String reason) {
        UserSession session = repository.findById(sessionId)
                .filter(candidate -> candidate.getUser().getId().equals(userId))
                .orElseThrow(() -> new BadCredentialsException("Sessão ausente ou inválida"));
        if (session.getStatus() == SessionStatus.ACTIVE) {
            close(session, SessionStatus.ENDED, truncate(reason, 100), Instant.now());
        }
        return session;
    }

    @Transactional
    public void revokeAll(String userId, String reason) {
        Instant now = Instant.now();
        repository.findByUserIdAndStatus(userId, SessionStatus.ACTIVE)
                .forEach(session -> close(session, SessionStatus.REVOKED, truncate(reason, 100), now));
    }

    @Scheduled(fixedDelayString = "${app.session.expiration-sweep-ms:60000}")
    @Transactional
    public void expireInactiveSessions() {
        repository.expireActiveSessions(Instant.now());
    }

    private void close(UserSession session, SessionStatus status, String reason, Instant now) {
        session.setStatus(status);
        session.setEndedAt(now);
        session.setLastActivityAt(now);
        session.setClosureReason(reason);
        redisTemplate.delete(ACTIVE_SESSION_KEY_PREFIX + session.getId());
    }

    private void cacheActive(UserSession session) {
        Duration ttl = Duration.between(Instant.now(), session.getExpiresAt());
        if (!ttl.isNegative() && !ttl.isZero()) {
            redisTemplate.opsForValue().set(
                    ACTIVE_SESSION_KEY_PREFIX + session.getId(), session.getUser().getId(), ttl);
        }
    }

    private static HttpServletRequest currentRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet.getRequest() : null;
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String value = forwarded == null || forwarded.isBlank() ? request.getRemoteAddr() : forwarded.split(",", 2)[0].trim();
        return truncate(value, 45);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.isBlank()) return null;
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }
}
