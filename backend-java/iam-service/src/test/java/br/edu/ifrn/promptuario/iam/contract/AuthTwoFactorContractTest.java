package br.edu.ifrn.promptuario.iam.contract;

import br.edu.ifrn.promptuario.iam.controller.AuthController;
import br.edu.ifrn.promptuario.iam.dto.LoginRequestDTO;
import br.edu.ifrn.promptuario.iam.dto.TokenResponseDTO;
import br.edu.ifrn.promptuario.iam.exception.ForbiddenException;
import br.edu.ifrn.promptuario.iam.exception.GlobalExceptionHandler;
import br.edu.ifrn.promptuario.iam.service.AuthService;
import br.edu.ifrn.promptuario.iam.service.IamAuditService;
import br.edu.ifrn.promptuario.iam.service.SessionService;
import br.edu.ifrn.promptuario.iam.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class AuthTwoFactorContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AuthService authService;

    @MockBean
    private UserService userService;

    @MockBean
    private IamAuditService iamAuditService;

    @MockBean
    private SessionService sessionService;

    @Test
    void loginAcceptsTotpCodeInTheExistingLoginContract() throws Exception {
        when(authService.login(any(LoginRequestDTO.class)))
                .thenReturn(new TokenResponseDTO("access-token", "refresh-token", 900, "session-1", null));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"secret","totp_code":"123456"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").value("access-token"))
                .andExpect(jsonPath("$.refresh_token").value("refresh-token"))
                .andExpect(jsonPath("$.token_type").value("bearer"))
                .andExpect(jsonPath("$.session_id").value("session-1"));

        ArgumentCaptor<LoginRequestDTO> request = ArgumentCaptor.forClass(LoginRequestDTO.class);
        verify(authService).login(request.capture());
        assertThat(request.getValue().totpCode()).isEqualTo("123456");
    }

    @Test
    void loginReturnsForbiddenWhenTheEnabledAccountRejectsTotpCode() throws Exception {
        when(authService.login(any(LoginRequestDTO.class)))
                .thenThrow(new ForbiddenException("Código de autenticação em dois fatores inválido"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"secret","totp_code":"000000"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Acesso negado"))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"));
    }

    @Test
    void loginWithoutTotpCodeStillUsesTheSameEndpointAndPayloadContract() throws Exception {
        when(authService.login(any(LoginRequestDTO.class)))
                .thenThrow(new ForbiddenException("Código de autenticação em dois fatores é obrigatório"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"secret"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        ArgumentCaptor<LoginRequestDTO> request = ArgumentCaptor.forClass(LoginRequestDTO.class);
        verify(authService).login(request.capture());
        assertThat(request.getValue().totpCode()).isNull();
    }

    @Test
    void invalidLoginPayloadIsRejectedBeforeAuthenticationService() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":"secret","totp_code":"123456"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verify(authService, never()).login(any(LoginRequestDTO.class));
    }
}
