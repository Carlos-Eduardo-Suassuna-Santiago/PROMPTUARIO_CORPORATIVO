package br.edu.ifrn.promptuario.backup;

import br.edu.ifrn.promptuario.backup.config.SecurityConfig;
import br.edu.ifrn.promptuario.backup.controller.BackupOperationController;
import br.edu.ifrn.promptuario.backup.controller.RestoreOperationController;
import br.edu.ifrn.promptuario.backup.service.BackupOrchestratorService;
import br.edu.ifrn.promptuario.backup.service.RestoreOrchestratorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@WebMvcTest(controllers = {BackupOperationController.class, RestoreOperationController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "app.security.jwt.secret=test-secret-key-with-at-least-32-characters"
})
class BackupApiContractTest {

    @Autowired MockMvc mvc;

    @MockBean BackupOrchestratorService backupService;
    @MockBean RestoreOrchestratorService restoreService;

    @Test
    void exposesHealthWithoutAuthenticationOnDirectService() throws Exception {
        mvc.perform(get("/healthz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
        mvc.perform(get("/api/v1/backups/healthz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.service").value("backup-service"));
    }

    @Test
    void protectsStatusExecuteAndRestoreWithoutJwt() throws Exception {
        mvc.perform(get("/api/v1/backups/status")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/backups/execute")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/backups/restore").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"postgres\",\"target\":\"iam_db\",\"file\":\"backup.enc\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsAdminToCallExecuteAndRejectsDoctor() throws Exception {
        mvc.perform(post("/api/v1/backups/execute").with(jwtWithRole("ADMIN")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value("Backup sob demanda iniciado em background"));
        mvc.perform(post("/api/v1/backups/execute").with(jwtWithRole("DOCTOR")))
                .andExpect(status().isForbidden());
    }

    private SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor jwtWithRole(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))
                .jwt(token -> token.claim("roles", List.of(role)));
    }
}
