package br.edu.ifrn.promptuario.reporting.web;

import br.edu.ifrn.promptuario.reporting.service.AuditQueryService;
import br.edu.ifrn.promptuario.reporting.service.AuditQueryService.AuditPeriod;
import br.edu.ifrn.promptuario.reporting.service.AuditQueryService.AuditSummary;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditControllerTest {
    private final AuditQueryService service = mock(AuditQueryService.class);
    private final AuditController controller = new AuditController(service);

    @Test
    void allowsAdministratorToReadTheSummary() {
        AuditSummary expected = new AuditSummary(
                new AuditPeriod(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-12-01")),
                3, Map.of("UPDATE", 3L), Map.of("iam-service", 3L), Map.of("users", 3L));
        when(service.summary(null, null)).thenReturn(expected);

        AuditSummary actual = controller.summary("ADMIN", null, null);

        assertSame(expected, actual);
        verify(service).summary(null, null);
    }

    @Test
    void rejectsNonAdministratorBeforeQueryingAuditData() {
        assertThrows(AuditForbiddenException.class,
                () -> controller.summary("DOCTOR", null, null));
    }

    @Test
    void rejectsRequestsWithoutGatewayIdentity() {
        assertThrows(AuditForbiddenException.class,
                () -> controller.suspicious(null));
    }
}
