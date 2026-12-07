package br.edu.ifrn.promptuario.iam.service;

import br.edu.ifrn.promptuario.iam.model.AuditLog;
import br.edu.ifrn.promptuario.iam.model.User;
import br.edu.ifrn.promptuario.iam.repository.AuditLogRepository;
import br.edu.ifrn.promptuario.iam.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

@Service
public class IamAuditService {
    private final AuditLogRepository repository;
    private final UserRepository userRepository;
    public IamAuditService(AuditLogRepository repository, UserRepository userRepository) { this.repository = repository; this.userRepository = userRepository; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String table, String operation, User target, Map<String, Object> oldValues,
                       Map<String, Object> newValues) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actorId = auth == null ? null : auth.getName();
        String actorRole = auth == null ? null : auth.getAuthorities().stream().findFirst()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", "")).orElse(null);
        String actorEmail = actorId == null ? null : userRepository.findById(actorId)
                .map(User::getEmail).orElse(null);
        HttpServletRequest request = currentRequest();
        String ip = request == null ? null : first(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
        if (ip != null && ip.contains(",")) ip = ip.split(",", 2)[0].trim();
        repository.save(new AuditLog(table, operation, target == null ? null : target.getId(), sessionId(request), actorId,
                actorRole, actorEmail, oldValues, newValues, ip,
                request == null ? null : request.getHeader("X-Request-Id"),
                request == null ? null : request.getHeader("X-Correlation-Id")));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRequest(String path, String method, int status, String recordId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) return;
        String actorId = auth.getName();
        String role = auth.getAuthorities().stream().findFirst()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", "")).orElse(null);
        String email = userRepository.findById(actorId).map(User::getEmail).orElse(null);
        HttpServletRequest request = currentRequest();
        repository.save(new AuditLog(path, "HTTP_" + method, validRecordId(recordId), sessionId(request), actorId,
                role, email, null, Map.of("status", status), requestIp(request),
                request == null ? null : request.getHeader("X-Request-Id"),
                request == null ? null : request.getHeader("X-Correlation-Id")));
    }

    @Transactional
    public void recordSessionEvent(String operation, br.edu.ifrn.promptuario.iam.model.UserSession session,
                                   User user, Map<String, Object> newValues) {
        recordSessionEvent(operation, session.getId(), user, newValues);
    }

    @Transactional
    public void recordSessionEvent(String operation, String sessionId, User user,
                                   Map<String, Object> newValues) {
        HttpServletRequest request = currentRequest();
        repository.save(new AuditLog("user_sessions", operation, sessionId, sessionId, user.getId(),
                user.getRole().name(), user.getEmail(), null, newValues, requestIp(request),
                request == null ? null : request.getHeader("X-Request-Id"),
                request == null ? null : request.getHeader("X-Correlation-Id")));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAuthenticationFailure(String submittedEmail) {
        String normalizedEmail = submittedEmail == null ? null : submittedEmail.trim().toLowerCase(java.util.Locale.ROOT);
        User knownUser = normalizedEmail == null ? null : userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        HttpServletRequest request = currentRequest();
        repository.save(new AuditLog("user_sessions", "AUTH_LOGIN_FAILED", null, null,
                knownUser == null ? null : knownUser.getId(), knownUser == null ? null : knownUser.getRole().name(),
                normalizedEmail, null, Map.of("success", false), requestIp(request),
                request == null ? null : request.getHeader("X-Request-Id"),
                request == null ? null : request.getHeader("X-Correlation-Id")));
    }

    private static String first(String... values) { for (String v : values) if (v != null && !v.isBlank()) return v; return null; }
    private static HttpServletRequest currentRequest() { var a = RequestContextHolder.getRequestAttributes(); return a instanceof ServletRequestAttributes s ? s.getRequest() : null; }
    private static String sessionId(HttpServletRequest request) {
        Object value = request == null ? null : request.getAttribute(SessionService.REQUEST_ATTRIBUTE);
        return value == null ? null : value.toString();
    }
    private static String requestIp(HttpServletRequest request) {
        if (request == null) return null;
        String ip = first(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
        return ip != null && ip.contains(",") ? ip.split(",", 2)[0].trim() : ip;
    }
    private String validRecordId(String recordId) {
        if (!"00000000-0000-0000-0000-000000000000".equals(recordId)) return recordId;
        return userRepository.existsById(recordId) ? recordId : null;
    }
}
