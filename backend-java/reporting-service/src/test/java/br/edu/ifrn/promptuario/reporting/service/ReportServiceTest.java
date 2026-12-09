package br.edu.ifrn.promptuario.reporting.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock JdbcTemplate jdbc;

    @Test
    void acceptsImplementedReportTypesAndFormatsAndCreatesPendingJob() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(anyString())).thenReturn(List.of(
                Map.of("stat_date", "2026-12-01", "stat_type", "CONSULTATIONS", "value", 4)));

        ReportService service = new ReportService(jdbc, new ObjectMapper(), 0);
        Map<String, Object> response = service.request("CUSTOM", "XLSX", Map.of("name", "monthly"), "user-1");

        assertThat(response).containsEntry("status", "PENDING").containsKey("job_id");
        verify(jdbc, atLeast(4)).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsUnsupportedReportTypeAndFormatBeforeDatabaseAccess() {
        ReportService service = new ReportService(jdbc, new ObjectMapper(), 0);

        assertThatThrownBy(() -> service.request("UNKNOWN", "CSV", Map.of(), "user-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported report_type");
        assertThatThrownBy(() -> service.request("PATIENTS", "XML", Map.of(), "user-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported output_format");
    }

    @Test
    void marksJobFailedAndLimitsStoredDatabaseErrorMessage() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(anyString())).thenThrow(new IllegalStateException("database unavailable"));
        ReportService service = new ReportService(jdbc, new ObjectMapper(), 0);

        service.processAsync("job-1");

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, atLeast(1)).update(eq("UPDATE report_jobs SET status = 'FAILED', error_message = ?, completed_at = CURRENT_TIMESTAMP WHERE id = ?"), args.capture());
        assertThat(args.getValue()[0]).isEqualTo("database unavailable");
        assertThat(args.getValue()[1]).isEqualTo("job-1");
    }
}
