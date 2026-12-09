package br.edu.ifrn.promptuario.backup.controller;

import br.edu.ifrn.promptuario.backup.model.DatabaseTarget;
import br.edu.ifrn.promptuario.backup.service.RestoreOrchestratorService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestoreOperationControllerTest {

    @Mock RestoreOrchestratorService restoreService;

    @Test
    void rejectsIncompleteRestoreRequestWithBadRequest() {
        RestoreOperationController controller = new RestoreOperationController();
        ReflectionTestUtils.setField(controller, "restoreOrchestratorService", restoreService);

        var response = controller.restore(new RestoreOperationController.RestoreRequest(null, "iam_db", "artifact.enc", null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).containsEntry("error", "Campos obrigatórios: kind, target, file");
    }

    @Test
    void rejectsUnknownDatabaseKindWithoutCallingRestore() {
        RestoreOperationController controller = new RestoreOperationController();
        ReflectionTestUtils.setField(controller, "restoreOrchestratorService", restoreService);

        var response = controller.restore(new RestoreOperationController.RestoreRequest("oracle", "iam_db", "artifact.enc", null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error").toString()).contains("Tipo de banco inválido");
        verify(restoreService, org.mockito.Mockito.never()).restoreDatabase(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void returnsSuccessContractForPostgresRestore() {
        RestoreOperationController controller = new RestoreOperationController();
        ReflectionTestUtils.setField(controller, "restoreOrchestratorService", restoreService);
        ReflectionTestUtils.setField(controller, "meterRegistry", new SimpleMeterRegistry());
        when(restoreService.restoreDatabase("iam_db", "backup.enc", "sha256"))
                .thenReturn(new RestoreOrchestratorService.RestoreOutcome(true, DatabaseTarget.IAM_DB,
                        "iam_db", "backup.enc", 42, "Restauração concluída"));

        var response = controller.restore(new RestoreOperationController.RestoreRequest(
                "postgres", "iam_db", "backup.enc", "sha256"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "success")
                .containsEntry("target", "iam_db")
                .containsEntry("artifact", "backup.enc")
                .containsEntry("durationMillis", 42L);
        verify(restoreService).restoreDatabase(eq("iam_db"), eq("backup.enc"), eq("sha256"));
    }

    @Test
    void mapsFailedRestoreToInternalServerError() {
        RestoreOperationController controller = new RestoreOperationController();
        ReflectionTestUtils.setField(controller, "restoreOrchestratorService", restoreService);
        when(restoreService.restoreDatabase("ai_db", "backup.archive", null))
                .thenReturn(new RestoreOrchestratorService.RestoreOutcome(false, DatabaseTarget.MONGO_AI_DB,
                        "ai_db", "backup.archive", 5, "SHA-256 divergente"));

        var response = controller.restore(new RestoreOperationController.RestoreRequest(
                "mongo", "ai_db", "backup.archive", null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).containsEntry("status", "failed")
                .containsEntry("message", "SHA-256 divergente");
    }
}
