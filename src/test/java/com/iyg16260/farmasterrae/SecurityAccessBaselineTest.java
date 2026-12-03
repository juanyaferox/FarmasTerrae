package com.iyg16260.farmasterrae;

import com.iyg16260.farmasterrae.dto.user.UserDTO;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.PersistentLoginRepository;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.service.UserService;
import com.iyg16260.farmasterrae.support.TestCredentials;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.filter.OrderedHiddenHttpMethodFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.rememberme.AbstractRememberMeServices;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:securitytestdb;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class SecurityAccessBaselineTest {

    private static final String REMEMBER_ME = AbstractRememberMeServices.SPRING_SECURITY_REMEMBER_ME_COOKIE_KEY;
    private static final String MALFORMED_COOKIE_VALUE = "%%%";
    private static final String AUTHENTICATED_PAGE = "/auth/changePassword";

    private final MockMvc mockMvc;
    private final RememberMeServices rememberMeServices;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PersistentLoginRepository persistentLoginRepository;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;

    @Autowired
    SecurityAccessBaselineTest(MockMvc mockMvc, RememberMeServices rememberMeServices, UserRepository userRepository,
                               ProfileRepository profileRepository, PersistentLoginRepository persistentLoginRepository,
                               UserService userService, PasswordEncoder passwordEncoder) {
        this.mockMvc = mockMvc;
        this.rememberMeServices = rememberMeServices;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.persistentLoginRepository = persistentLoginRepository;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/", "/products", "/products/categories", "/cart",
            "/auth", "/auth/register", "/auth/forgotPassword", "/auth/resetPassword",
            "/css/tokens.css", "/favicon.ico"
    })
    void publicRoutesAreAvailableAnonymously(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/dashboard", "/user/dashboard", "/order", AUTHENTICATED_PAGE, "/unmapped-route"})
    void protectedAndUnlistedRoutesRejectAnonymousUsers(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(request().attribute("errorCode", 401))
                .andExpect(forwardedUrl("/common/error"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void regularUserCannotAccessAdminDashboard() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(request().attribute("errorCode", 403))
                .andExpect(forwardedUrl("/common/error"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanAccessAdminDashboard() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk());
    }

    @Test
    void postWithoutCsrfTokenIsRejected() throws Exception {
        mockMvc.perform(post("/auth/register"))
                .andExpect(request().attribute("errorCode", 403))
                .andExpect(forwardedUrl("/common/error"));
    }

    @Test
    void orderedHiddenMethodFilterRunsBeforeSpringSecurity(@Autowired OrderedHiddenHttpMethodFilter filter) {
        assertThat(filter.getOrder()).isLessThan(SecurityProperties.DEFAULT_FILTER_ORDER);
    }

    @Test
    void resetPasswordPageNeverLeaksTheLinkThroughTheReferrer() throws Exception {
        mockMvc.perform(get("/auth/resetPassword").param("token", ResetTokenUtils.generateRawToken()))
                .andExpect(status().isOk())
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(content().string(containsString(AuthMessages.INVALID_OR_EXPIRED_LINK)));
    }

    @Test
    void invalidRegistrationKeepsPublicFieldsClearsSecretsAndPersistsNothing() throws Exception {
        String weak = TestCredentials.withoutDigit();
        long usersBefore = userRepository.count();

        mockMvc.perform(post("/auth/register").with(csrf())
                        .param("username", "bad username")
                        .param("email", "preserved@example.com")
                        .param("password", weak)
                        .param("confirmPassword", weak))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/register"))
                .andExpect(model().attributeHasFieldErrors("registerForm", "username", "passwordPolicyValid"))
                .andExpect(content().string(containsString("preserved@example.com")))
                .andExpect(content().string(not(containsString(weak))));
        assertThat(userRepository.count()).isEqualTo(usersBefore);
    }

    @Test
    void registeringATakenUsernameAnswers409() throws Exception {
        User existing = persistUser("USER", TestCredentials.validCredential());
        String credential = TestCredentials.validCredential();

        mockMvc.perform(post("/auth/register").with(csrf())
                        .param("username", existing.getUsername())
                        .param("email", "other_" + existing.getEmail())
                        .param("password", credential)
                        .param("confirmPassword", credential))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString(AuthMessages.USERNAME_TAKEN)))
                .andExpect(content().string(not(containsString(credential))));
    }

    @Test
    void staleRememberMeCookieIsCancelledWithoutServerError() throws Exception {
        mockMvc.perform(get("/auth").cookie(new Cookie(REMEMBER_ME, MALFORMED_COOKIE_VALUE)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void rememberMeCookieIsHttpOnlyStrictAndSecureOverHttps() {
        User member = persistUser("USER", TestCredentials.validCredential());
        MockHttpServletRequest secureRequest = new MockHttpServletRequest();
        secureRequest.setSecure(true);

        String setCookie = issueRememberMeCookieHeader(member, secureRequest);

        assertThat(setCookie).contains("HttpOnly", "SameSite=Strict", "Secure");
    }

    @Test
    void rememberMeCookieAuthenticatesAnActiveUser() throws Exception {
        Cookie cookie = issueRememberMeCookie(persistUser("USER", TestCredentials.validCredential()));

        mockMvc.perform(get(AUTHENTICATED_PAGE).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(authenticated());
    }

    @Test
    void renamingRevokesRememberMeSoTheNextOwnerOfTheOldUsernameIsNotHijacked() throws Exception {
        User original = persistUser("USER", TestCredentials.validCredential());
        String oldUsername = original.getUsername();
        Cookie cookie = issueRememberMeCookie(original);

        renameUser(original, uniqueUsername());
        persistUser("USER", TestCredentials.validCredential(), oldUsername);

        assertRememberMeRevoked(cookie, oldUsername);
    }

    @Test
    void roleChangeRevokesRememberMe() throws Exception {
        User member = persistUser("USER", TestCredentials.validCredential());
        Cookie cookie = issueRememberMeCookie(member);

        userService.updateUserById(member.getId(), details(member, member.getUsername(), "ADMIN"));

        assertRememberMeRevoked(cookie, member.getUsername());
    }

    @Test
    void softDeletionRevokesRememberMe() throws Exception {
        User member = persistUser("USER", TestCredentials.validCredential());
        String username = member.getUsername();
        Cookie cookie = issueRememberMeCookie(member);

        userService.deleteUserById(member.getId());

        assertRememberMeRevoked(cookie, username);
    }

    @Test
    void softDeletedUserCannotLogIn() throws Exception {
        String credential = TestCredentials.validCredential();
        User member = persistUser("USER", credential);
        mockMvc.perform(formLogin("/auth").user(member.getUsername()).password(credential))
                .andExpect(authenticated());

        userService.deleteUserById(member.getId());

        mockMvc.perform(formLogin("/auth").user(member.getUsername()).password(credential))
                .andExpect(unauthenticated());
    }

    private void assertRememberMeRevoked(Cookie cookie, String username) throws Exception {
        assertThat(persistentLoginRepository.findAll())
                .noneMatch(login -> login.getUsername().equals(username));
        mockMvc.perform(get(AUTHENTICATED_PAGE).cookie(cookie))
                .andExpect(request().attribute("errorCode", 401))
                .andExpect(unauthenticated());
    }

    private User persistUser(String role, String credential) {
        return persistUser(role, credential, uniqueUsername());
    }

    private User persistUser(String role, String credential, String username) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(uniqueUsername() + "@example.com");
        user.setPassword(passwordEncoder.encode(credential));
        user.setProfile(profileRepository.findByType(role));
        return userRepository.save(user);
    }

    private void renameUser(User user, String newUsername) {
        userService.updateUserById(user.getId(), details(user, newUsername, user.getProfile().getType()));
    }

    private Cookie issueRememberMeCookie(User user) {
        String setCookie = issueRememberMeCookieHeader(user, new MockHttpServletRequest());
        String value = setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
        return new Cookie(REMEMBER_ME, value);
    }

    private String issueRememberMeCookieHeader(User user, MockHttpServletRequest loginRequest) {
        loginRequest.setParameter(REMEMBER_ME, "on");
        MockHttpServletResponse loginResponse = new MockHttpServletResponse();
        rememberMeServices.loginSuccess(loginRequest, loginResponse,
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        String setCookie = loginResponse.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith(REMEMBER_ME + "=");
        return setCookie;
    }

    private static UserDTO details(User user, String username, String role) {
        UserDTO details = new UserDTO();
        details.setUsername(username);
        details.setEmail(user.getEmail());
        details.setType(role);
        return details;
    }

    private static String uniqueUsername() {
        return "u_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
