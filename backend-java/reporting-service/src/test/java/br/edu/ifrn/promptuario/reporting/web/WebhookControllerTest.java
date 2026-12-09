package br.edu.ifrn.promptuario.reporting.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookControllerTest {

    @Mock JdbcTemplate jdbc;

    @Test
    void rejectsSecretShorterThanSixteenCharactersAtRequestBoundary() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        var request = new WebhookController.WebhookRequest("https://example.com/hook", "short", "desc", true, 3, 60,
                List.of("report.completed"));

        assertThat(validator.validate(request))
                .anyMatch(error -> error.getPropertyPath().toString().equals("secret"));
    }

    @Test
    void createsWebhookButNeverReturnsSecret() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
                Map.of("id", "hook-1", "url", "https://example.com/hook", "secret", "secret-that-must-not-leak",
                        "events", "[\"report.completed\"]", "active", true)));
        WebhookController controller = new WebhookController(jdbc, new ObjectMapper());
        var request = new WebhookController.WebhookRequest("https://example.com/hook", "secret-that-is-long-enough",
                "reports", true, 3, 60, List.of("report.completed"));

        Map<String, Object> response = controller.create(request, "reporter-1");

        assertThat(response).containsEntry("id", "hook-1").doesNotContainKey("secret");
        assertThat(response.get("events")).isInstanceOf(List.class);
        verify(jdbc).update(anyString(), any(Object[].class));
    }

    @Test
    void removesWebhookOnlyWhenDatabaseReportsOneChangedRow() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        WebhookController controller = new WebhookController(jdbc, new ObjectMapper());

        assertThatThrownBy(() -> controller.delete("missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Webhook not found: missing");
    }
}
