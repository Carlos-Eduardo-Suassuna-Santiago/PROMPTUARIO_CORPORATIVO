package br.edu.ifrn.promptuario.iam.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

@Component
public class IamAuditRequestInterceptor implements HandlerInterceptor {
    private final IamAuditService auditService;
    private final SessionService sessionService;
    public IamAuditRequestInterceptor(IamAuditService auditService, SessionService sessionService) {
        this.auditService = auditService;
        this.sessionService = sessionService;
    }
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        String path = request.getRequestURI();
        if (path.startsWith("/actuator") || path.startsWith("/healthz") || path.startsWith("/api/v1/audit")) return;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) return;
        try {
            String recordId = resolveRecordId(request, auth);
            auditService.recordRequest(path, request.getMethod(), response.getStatus(), recordId);
            Object sessionId = request.getAttribute(SessionService.REQUEST_ATTRIBUTE);
            if (sessionId != null) sessionService.touch(sessionId.toString(), auth.getName());
        }
        catch (RuntimeException ignored) { }
    }

    @SuppressWarnings("unchecked")
    private static String resolveRecordId(HttpServletRequest request, Authentication authentication) {
        Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (attribute instanceof Map<?, ?> variables && !variables.isEmpty()) {
            String resolved = null;
            for (Object value : variables.values()) {
                if (value != null && !value.toString().isBlank()) resolved = value.toString();
            }
            return resolved;
        }
        return request.getRequestURI().equals("/api/v1/users/me") ? authentication.getName() : null;
    }
}
