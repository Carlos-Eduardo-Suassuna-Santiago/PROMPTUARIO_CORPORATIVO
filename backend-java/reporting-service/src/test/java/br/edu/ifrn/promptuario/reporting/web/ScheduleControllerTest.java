package br.edu.ifrn.promptuario.reporting.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class ScheduleControllerTest {

    @Mock JdbcTemplate jdbc;

    @Test
    void rejectsCronWithWrongNumberOfFieldsBeforeWriting() {
        ScheduleController controller = new ScheduleController(jdbc, new ObjectMapper());
        var request = new ScheduleController.ScheduleRequest("Daily", "CONSULTATIONS", "CSV", "every-day",
                Map.of(), List.of(), true);

        assertThatThrownBy(() -> controller.create(request, "admin-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("cron_expression must contain five fields");
    }

    @Test
    void createsScheduleWithJsonParametersAndRecipients() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
                Map.of("id", "schedule-1", "parameters", "{\"month\":12}",
                        "recipients", "[\"ops@example.com\"]", "active", true)));
        ScheduleController controller = new ScheduleController(jdbc, new ObjectMapper());
        var request = new ScheduleController.ScheduleRequest("Daily", "CONSULTATIONS", "CSV", "0 8 * * *",
                Map.of("month", 12), List.of("ops@example.com"), true);

        Map<String, Object> response = controller.create(request, "admin-1");

        assertThat(response).containsEntry("id", "schedule-1");
        assertThat(response.get("parameters")).isInstanceOf(Map.class);
        assertThat(response.get("recipients")).isInstanceOf(List.class);
        verify(jdbc).update(anyString(), any(Object[].class));
    }

    @Test
    void limitsPageSizeToOneHundred() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(0);
        ScheduleController controller = new ScheduleController(jdbc, new ObjectMapper());

        Map<String, Object> response = controller.list(0, 1000);

        assertThat(response).containsEntry("total", 0);
        verify(jdbc).queryForList(anyString(), org.mockito.ArgumentMatchers.eq(0), org.mockito.ArgumentMatchers.eq(100));
    }
}
