package br.edu.ifrn.promptuario.backup.controller;

import br.edu.ifrn.promptuario.backup.model.BackupJobExecution;
import br.edu.ifrn.promptuario.backup.model.ExecutionMode;
import br.edu.ifrn.promptuario.backup.service.BackupOrchestratorService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BackupOperationControllerTest {

    @Mock BackupOrchestratorService backupService;

    @Test
    void healthIsAvailableForDirectPort8006Contract() {
        BackupOperationController controller = new BackupOperationController();

        assertThat(controller.healthz())
                .containsEntry("status", "ok")
                .containsEntry("service", "backup-service")
                .containsEntry("version", "1.0.0-java");
    }

    @Test
    void executeReturnsServiceUnavailableWhenOrchestratorIsMissing() {
        BackupOperationController controller = new BackupOperationController();

        var response = controller.execute();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).containsEntry("error", "BackupOrchestratorService não disponível");
    }

    @Test
    void executeReturnsAcceptedAndStartsManualBackupInBackground() {
        BackupOperationController controller = new BackupOperationController();
        ReflectionTestUtils.setField(controller, "backupOrchestratorService", backupService);
        ReflectionTestUtils.setField(controller, "meterRegistry", new SimpleMeterRegistry());

        var response = controller.execute();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getBody()).containsEntry("message", "Backup sob demanda iniciado em background");
        verify(backupService, timeout(2_000)).executeFullBackup(ExecutionMode.MANUAL);
    }

    @Test
    void statusReturnsNotFoundWhenNoStatusFileExists() {
        BackupOperationController controller = new BackupOperationController();

        var response = controller.status();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isEqualTo(Map.of("error", "Nenhum status de backup disponível"));
    }
}
