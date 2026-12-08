package br.edu.ifrn.promptuario.iam;

import br.edu.ifrn.promptuario.iam.messaging.IamEventPublisher;
import br.edu.ifrn.promptuario.iam.repository.UserRepository;
import br.edu.ifrn.promptuario.iam.repository.UserSessionRepository;
import br.edu.ifrn.promptuario.iam.model.SessionStatus;
import br.edu.ifrn.promptuario.iam.security.JwtTokenProvider;
import br.edu.ifrn.promptuario.iam.service.TokenBlacklistService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AuthIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("iam_db").withUsername("iam").withPassword("iam_pass");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private TokenBlacklistService tokenBlacklistService;
    @Autowired private UserSessionRepository sessionRepository;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private IamEventPublisher eventPublisher;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Test
    void authenticatesSeedAdministratorAndReturnsValidJwt() throws Exception {
        String accessToken = login("admin@promptuario.health", "Admin@12345");
        assertThat(jwtTokenProvider.validateToken(accessToken)).isTrue();
    }

    @Test
    void appointmentProfessionalLookupReturnsOnlyStaffNamesToStaff() throws Exception {
        String adminId = userRepository.findByEmailIgnoreCase("admin@promptuario.health").orElseThrow().getId();
        String email = patientEmail();
        register(email);
        String patientId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        String ids = adminId + "," + patientId;
        String path = "/api/v1/users/appointment-professionals";
        String adminToken = login("admin@promptuario.health", "Admin@12345");
        mockMvc.perform(get(path).param("ids", ids).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(adminId))
                .andExpect(jsonPath("$[0].full_name").isString())
                .andExpect(jsonPath("$[0].email").doesNotExist());

        String patientToken = login(email, "SenhaSegura123");
        mockMvc.perform(get(path).param("ids", ids).header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void createsDistinctPersistentSessionsAndPreservesSessionOnRefresh() throws Exception {
        JsonNode firstLogin = loginResponse("admin@promptuario.health", "Admin@12345");
        JsonNode secondLogin = loginResponse("admin@promptuario.health", "Admin@12345");
        String firstSession = firstLogin.path("session_id").asText();
        String secondSession = secondLogin.path("session_id").asText();

        assertThat(firstSession).isNotBlank().isNotEqualTo(secondSession);
        assertThat(sessionRepository.findById(firstSession)).isPresent();
        assertThat(sessionRepository.findById(secondSession)).isPresent();

        String refreshedBody = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refresh_token\":\"" + firstLogin.path("refresh_token").asText() + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode refreshed = objectMapper.readTree(refreshedBody);
        assertThat(refreshed.path("session_id").asText()).isEqualTo(firstSession);
        assertThat(jwtTokenProvider.extractSessionId(refreshed.path("access_token").asText())).isEqualTo(firstSession);
    }

    @Test
    void logoutEndsSessionWithoutDeletingItsHistory() throws Exception {
        JsonNode tokens = loginResponse("admin@promptuario.health", "Admin@12345");
        String sessionId = tokens.path("session_id").asText();
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + tokens.path("access_token").asText())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refresh_token\":\"" + tokens.path("refresh_token").asText() + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(sessionRepository.findById(sessionId).orElseThrow().getStatus()).isEqualTo(SessionStatus.ENDED);
    }

    @Test
    void registersPatientAndPersistsIt() throws Exception {
        String email = patientEmail();
        mockMvc.perform(post("/api/v1/auth/register-patient").contentType(MediaType.APPLICATION_JSON)
                        .content(patientPayload(email)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.email").value(email));
        assertThat(userRepository.findByEmailIgnoreCase(email)).isPresent();
    }

    @Test
    void logoutAddsAccessTokenToRedisBlacklist() throws Exception {
        String email = patientEmail();
        register(email);
        String accessToken = login(email, "SenhaSegura123");
        mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refresh_token\":\"ignored\"}"))
                .andExpect(status().isNoContent());
        assertThat(tokenBlacklistService.isBlacklisted(accessToken)).isTrue();
    }

    @Test
    void rejectsProtectedEndpointAfterLogout() throws Exception {
        String email = patientEmail();
        register(email);
        String token = login(email, "SenhaSegura123");
        mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"refresh_token\":\"ignored\"}"));
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deactivatedUserCannotLoginAgain() throws Exception {
        String email = patientEmail();
        register(email);
        String patientId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        String adminToken = login("admin@promptuario.health", "Admin@12345");
        mockMvc.perform(delete("/api/v1/users/{id}", patientId).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Solicitação administrativa\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"SenhaSegura123\"}"))
                .andExpect(status().isForbidden());
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register-patient").contentType(MediaType.APPLICATION_JSON).content(patientPayload(email)))
                .andExpect(status().isCreated());
    }

    private String login(String email, String password) throws Exception {
        return loginResponse(email, password).path("access_token").asText();
    }

    private JsonNode loginResponse(String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private String patientEmail() { return "patient-" + UUID.randomUUID() + "@promptuario.health"; }
    private String patientPayload(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"SenhaSegura123\",\"full_name\":\"Paciente de Teste\"}";
    }
}
