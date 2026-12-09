package br.edu.ifrn.promptuario.shared.audit;

import br.edu.ifrn.promptuario.shared.model.AuditLog;
import br.edu.ifrn.promptuario.shared.repository.AuditLogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditServiceTest {

    @Mock AuditLogRepository repository;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void recordsActorClaimsAndRequestCorrelationHeaders() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("user-1")
                .claim("user_id", "user-1")
                .claim("sid", "session-1")
                .claim("email", "doctor@example.com")
                .claim("role", "DOCTOR")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.5");
        request.addHeader("X-Request-Id", "request-1");
        request.addHeader("X-Correlation-Id", "correlation-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        AuditService service = new AuditService(repository);
        service.record("appointments", "UPDATE", "appointment-1", null,
                Map.of("status", "SCHEDULED"), Map.of("status", "CANCELLED"));

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).save(captor.capture());
        AuditLog log = captor.getValue();
        assertThat(log.getServiceName()).isEqualTo("patient-clinical-service");
        assertThat(log.getTableName()).isEqualTo("appointments");
        assertThat(log.getOperation()).isEqualTo("UPDATE");
        assertThat(log.getRecordId()).isEqualTo("appointment-1");
        assertThat(log.getUserId()).isEqualTo("user-1");
        assertThat(log.getSessionId()).isEqualTo("session-1");
        assertThat(log.getUserRole()).isEqualTo("DOCTOR");
        assertThat(log.getUserEmail()).isEqualTo("doctor@example.com");
        assertThat(log.getIpAddress()).isEqualTo("203.0.113.7");
        assertThat(log.getRequestId()).isEqualTo("request-1");
        assertThat(log.getCorrelationId()).isEqualTo("correlation-1");
        assertThat(log.getOldValues()).containsEntry("status", "SCHEDULED");
        assertThat(log.getNewValues()).containsEntry("status", "CANCELLED");
    }

    @Test
    void normalizesSentinelRecordIdToNull() {
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        AuditService service = new AuditService(repository);

        service.record("patients", "HTTP_GET", "00000000-0000-0000-0000-000000000000",
                "user-1", null, Map.of("status", 200));

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getRecordId()).isNull();
    }
}
