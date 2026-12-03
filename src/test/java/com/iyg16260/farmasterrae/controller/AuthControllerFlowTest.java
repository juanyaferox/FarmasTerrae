package com.iyg16260.farmasterrae.controller;

import com.iyg16260.farmasterrae.dto.auth.ChangePasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.ForgotPasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.RegisterFormDTO;
import com.iyg16260.farmasterrae.dto.auth.ResetPasswordRequestDTO;
import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.service.AuthService;
import com.iyg16260.farmasterrae.service.PasswordResetService;
import com.iyg16260.farmasterrae.support.TestCredentials;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:authcontrollerflowdb;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class AuthControllerFlowTest {

    private static final String FORGOT_FORM = "forgotPasswordRequest";
    private static final String RESET_FORM = "resetPasswordRequest";
    private static final String REGISTER_FORM = "registerForm";
    private static final String CHANGE_FORM = "changePasswordRequest";
    private static final String SESSION_ID = "session-42";

    private final MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private PasswordResetService passwordResetService;

    @Autowired
    AuthControllerFlowTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void forgotPasswordFormStartsEmpty() throws Exception {
        mockMvc.perform(get("/auth/forgotPassword"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/forgot-password"))
                .andExpect(model().attribute(FORGOT_FORM, hasProperty("email", nullValue())));
    }

    @Test
    void validForgotPasswordRequestIsDelegated() throws Exception {
        mockMvc.perform(post("/auth/forgotPassword").with(csrf()).param("email", "member@example.com"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/forgot-password"));

        verify(passwordResetService).requestPasswordReset(any(ForgotPasswordRequestDTO.class));
    }

    @Test
    void malformedForgotPasswordRequestIsNotDelegated() throws Exception {
        mockMvc.perform(post("/auth/forgotPassword").with(csrf()).param("email", "not-an-email"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors(FORGOT_FORM, "email"));

        verifyNoInteractions(passwordResetService);
    }

    @Test
    void resetFormWithoutLinkNeverLeaksTheReferrer() throws Exception {
        mockMvc.perform(get("/auth/resetPassword"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/reset-password"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(model().attribute(RESET_FORM, hasProperty("message", nullValue())));

        verifyNoInteractions(passwordResetService);
    }

    @Test
    void resetFormWithAUsableLinkShowsNoError() throws Exception {
        String rawToken = ResetTokenUtils.generateRawToken();
        when(passwordResetService.isResetTokenUsable(rawToken)).thenReturn(true);

        mockMvc.perform(get("/auth/resetPassword").param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(model().attribute(RESET_FORM, allOf(
                        hasProperty("token", is(rawToken)),
                        hasProperty("message", nullValue()))));
    }

    @Test
    void resetFormWithAnUnusableLinkShowsTheError() throws Exception {
        String rawToken = ResetTokenUtils.generateRawToken();
        when(passwordResetService.isResetTokenUsable(rawToken)).thenReturn(false);

        mockMvc.perform(get("/auth/resetPassword").param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(content().string(containsString(AuthMessages.INVALID_OR_EXPIRED_LINK)));
    }

    @Test
    void validResetIsDelegatedAndSecretsAreCleared() throws Exception {
        String credential = TestCredentials.validCredential();

        mockMvc.perform(post("/auth/resetPassword").with(csrf())
                        .param("token", ResetTokenUtils.generateRawToken())
                        .param("newPassword", credential)
                        .param("confirmPassword", credential))
                .andExpect(status().isOk())
                .andExpect(model().attribute(RESET_FORM, allOf(
                        hasProperty("newPassword", nullValue()),
                        hasProperty("confirmPassword", nullValue()))))
                .andExpect(content().string(not(containsString(credential))));

        verify(passwordResetService).resetPassword(any(ResetPasswordRequestDTO.class));
    }

    @Test
    void invalidResetIsNotDelegated() throws Exception {
        String weak = TestCredentials.withoutUppercase();

        mockMvc.perform(post("/auth/resetPassword").with(csrf())
                        .param("newPassword", weak)
                        .param("confirmPassword", weak))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors(RESET_FORM, "token", "passwordPolicyValid"))
                .andExpect(model().attribute(RESET_FORM, hasProperty("message", is(
                        AuthMessages.RESET_FORM_INVALID))))
                .andExpect(content().string(not(containsString(weak))));

        verifyNoInteractions(passwordResetService);
    }

    @Test
    void registerFormStartsEmpty() throws Exception {
        mockMvc.perform(get("/auth/register"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/register"))
                .andExpect(model().attributeExists(REGISTER_FORM));
    }

    @Test
    void successfulRegistrationRedirectsToLoginWithAFlashMessage() throws Exception {
        String credential = TestCredentials.validCredential();

        mockMvc.perform(registration("new_user", credential, credential))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/auth"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(authService).registerUser(any(RegisterFormDTO.class));
    }

    @Test
    void invalidRegistrationKeepsPublicFieldsAndClearsSecrets() throws Exception {
        String credential = TestCredentials.validCredential();

        mockMvc.perform(registration("bad name", credential, TestCredentials.validCredential()))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors(REGISTER_FORM, "username", "confirmationValid"))
                .andExpect(model().attribute("error", AuthMessages.REVIEW_FIELDS))
                .andExpect(model().attribute(REGISTER_FORM, allOf(
                        hasProperty("email", is("preserved@example.com")),
                        hasProperty("password", nullValue()),
                        hasProperty("confirmPassword", nullValue()))))
                .andExpect(content().string(not(containsString(credential))));

        verifyNoInteractions(authService);
    }

    @Test
    void conflictingRegistrationAnswers409WithTheReason() throws Exception {
        String credential = TestCredentials.validCredential();
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, AuthMessages.USERNAME_TAKEN))
                .when(authService).registerUser(any(RegisterFormDTO.class));

        mockMvc.perform(registration("taken_user", credential, credential))
                .andExpect(status().isConflict())
                .andExpect(view().name("auth/register"))
                .andExpect(model().attribute("error", AuthMessages.USERNAME_TAKEN))
                .andExpect(model().attribute(REGISTER_FORM, allOf(
                        hasProperty("username", is("taken_user")),
                        hasProperty("password", nullValue()))))
                .andExpect(content().string(not(containsString(credential))));
    }

    @Test
    void rejectionWithoutReasonFallsBackToTheGenericSummary() throws Exception {
        String credential = TestCredentials.validCredential();
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT)).when(authService).registerUser(any(RegisterFormDTO.class));

        mockMvc.perform(registration("taken_user", credential, credential))
                .andExpect(status().isConflict())
                .andExpect(model().attribute("error", AuthMessages.REVIEW_FIELDS));
    }

    @Test
    void changePasswordFormRequiresNoInput() throws Exception {
        mockMvc.perform(get("/auth/changePassword").with(user(member())))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/new-password"))
                .andExpect(model().attributeExists(CHANGE_FORM));
    }

    @Test
    void validChangeIsDelegatedWithTheCurrentSessionAndSecretsAreCleared() throws Exception {
        User member = member();
        String current = TestCredentials.validCredential();
        String replacement = TestCredentials.validCredential();

        mockMvc.perform(post("/auth/changePassword").with(csrf()).with(user(member))
                        .session(new MockHttpSession(null, SESSION_ID))
                        .param("currentPassword", current)
                        .param("newPassword", replacement)
                        .param("confirmPassword", replacement))
                .andExpect(status().isOk())
                .andExpect(model().attribute(CHANGE_FORM, allOf(
                        hasProperty("currentPassword", nullValue()),
                        hasProperty("newPassword", nullValue()),
                        hasProperty("confirmPassword", nullValue()))))
                .andExpect(content().string(allOf(not(containsString(current)), not(containsString(replacement)))));

        verify(authService).changePassword(any(ChangePasswordRequestDTO.class), eq(member), eq(SESSION_ID));
    }

    @Test
    void invalidChangeIsNotDelegated() throws Exception {
        String replacement = TestCredentials.validCredential();

        mockMvc.perform(post("/auth/changePassword").with(csrf()).with(user(member()))
                        .param("newPassword", replacement)
                        .param("confirmPassword", replacement))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors(CHANGE_FORM, "currentPassword"))
                .andExpect(model().attribute(CHANGE_FORM, hasProperty("message", notNullValue())));

        verifyNoInteractions(authService);
    }

    @Test
    void requestWithoutSessionPassesANullSessionId() {
        AuthController controller = new AuthController(authService, passwordResetService);
        ChangePasswordRequestDTO request = new ChangePasswordRequestDTO();
        User member = member();

        controller.changePassword(request, new BeanPropertyBindingResult(request, CHANGE_FORM), member,
                new MockHttpServletRequest());

        verify(authService).changePassword(eq(request), eq(member), isNull());
        assertThat(request.getCurrentPassword()).isNull();
    }

    private static MockHttpServletRequestBuilder registration(String username, String credential, String confirmation) {
        return post("/auth/register").with(csrf())
                .param("username", username)
                .param("email", "preserved@example.com")
                .param("password", credential)
                .param("confirmPassword", confirmation);
    }

    private static User member() {
        Profile profile = new Profile();
        profile.setType("USER");
        User member = new User();
        member.setId(42L);
        member.setUsername("member");
        member.setProfile(profile);
        return member;
    }
}
