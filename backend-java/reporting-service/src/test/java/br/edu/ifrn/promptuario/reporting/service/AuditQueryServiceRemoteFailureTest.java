package br.edu.ifrn.promptuario.reporting.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditQueryServiceRemoteFailureTest {

    @Mock JdbcTemplate iam;
    @Mock JdbcTemplate clinical;

    @Test
    void exposesIamSourceFailureAsAuditUnavailable() {
        when(iam.queryForObject(anyString(), any(Class.class), any(Object[].class)))
                .thenThrow(new DataAccessResourceFailureException("IAM database unavailable"));
        AuditQueryService service = serviceWithSources();

        assertThatThrownBy(() -> service.logs(new AuditQueryService.AuditFilter(
                "iam", null, null, null, null, null, null, null), 1, 20))
                .isInstanceOf(AuditUnavailableException.class)
                .hasMessageContaining("iam");
    }

    @Test
    void rejectsInvalidPageAndPageSizeBeforeRemoteCalls() {
        AuditQueryService service = serviceWithSources();
        AuditQueryService.AuditFilter filter = new AuditQueryService.AuditFilter(
                "clinical", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.logs(filter, 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.logs(filter, 1, 201))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private AuditQueryService serviceWithSources() {
        AuditQueryService service = new AuditQueryService(
                "jdbc:postgresql://iam.invalid/iam", "iam", "password",
                "jdbc:postgresql://clinical.invalid/clinical", "clinical", "password");
        ReflectionTestUtils.setField(service, "sources", Map.of("iam", iam, "clinical", clinical));
        return service;
    }
}
