package com.iyg16260.farmasterrae.config;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.annotation.web.configurers.LogoutConfigurer;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.rememberme.AbstractRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.util.StringUtils;

import java.io.IOException;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Package-private so tests can derive boundary values instead of repeating key literals. */
    static final int MIN_KEY_LENGTH = 32;
    private static final int REMEMBER_ME_VALIDITY_SECONDS = 604_800;
    private static final String ADMIN_ROLE = "ADMIN";
    private static final String USER_ROLE = "USER";
    private static final String ERROR_PAGE_PATH = "/common/error";
    private static final String LOGIN_PAGE_PATH = "/auth";
    private static final String[] PUBLIC_ROUTES = {
            "/", "/products/**", "/cart/**",
            "/auth", "/auth/register", "/auth/forgotPassword", "/auth/resetPassword",
            "/css/**", "/assets/**", "/js/**", "/favicon.ico",
            "/common/error", "/error"
    };
    private static final String[] AUTHENTICATED_ROUTES = {
            "/auth/changePassword", "/auth/changePassword/**", "/order/**"
    };

    private final String rememberMeKey;
    /** Only the dev profile enables the H2 console (H2 is not even on the production classpath). */
    private final boolean h2ConsoleEnabled;
    private final String h2ConsolePath;

    public SecurityConfig(
            @Value("${app.security}") String rememberMeKey,
            @Value("${spring.h2.console.enabled:false}") boolean h2ConsoleEnabled,
            @Value("${spring.h2.console.path:/h2-console}") String h2ConsolePath) {
        this.rememberMeKey = requireStrongRememberMeKey(rememberMeKey);
        this.h2ConsoleEnabled = h2ConsoleEnabled;
        this.h2ConsolePath = h2ConsolePath;
    }

    /**
     * Fails fast on start-up when the remember-me authentication key is missing or too short.
     */
    private static String requireStrongRememberMeKey(String key) {
        if (!StringUtils.hasText(key) || key.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException(
                    "app.security must be at least " + MIN_KEY_LENGTH + " characters");
        }
        return key;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Publishes session destruction events so the {@link SessionRegistry} forgets expired sessions. */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    public RememberMeServices rememberMeServices(UserDetailsService userDetailsService,
                                                 PersistentTokenRepository persistentTokenRepository) {
        StrictPersistentRememberMeServices services =
                new StrictPersistentRememberMeServices(rememberMeKey, userDetailsService, persistentTokenRepository);
        services.setTokenValiditySeconds(REMEMBER_ME_VALIDITY_SECONDS);
        return services;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   UserDetailsService userDetailsService,
                                                   RememberMeServices rememberMeServices,
                                                   SessionRegistry sessionRegistry) throws Exception {
        String h2ConsolePattern = h2ConsolePattern();
        http.userDetailsService(userDetailsService);
        configureAuthorization(http, h2ConsolePattern);
        configureDevH2ConsoleIfEnabled(http, h2ConsolePattern);
        configureAuthenticationAndSessions(http, rememberMeServices, sessionRegistry);
        configureExceptionHandling(http);
        return http.build();
    }

    /** Explicit allowlist of public routes; everything else requires an authenticated user. */
    private void configureAuthorization(HttpSecurity http, String h2ConsolePattern) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/admin/**").hasRole(ADMIN_ROLE)
                // Never public, whichever profile enables the console
                .requestMatchers(h2ConsolePattern).hasRole(ADMIN_ROLE)
                .requestMatchers("/user/**").hasAnyRole(USER_ROLE, ADMIN_ROLE)
                .requestMatchers(AUTHENTICATED_ROUTES).authenticated()
                .requestMatchers(PUBLIC_ROUTES).permitAll()
                .anyRequest().authenticated());
    }

    private String h2ConsolePattern() {
        return StringUtils.trimTrailingCharacter(h2ConsolePath, '/') + "/**";
    }

    /**
     * The H2 console posts forms without CSRF tokens and renders inside frames.
     * <p>
     * Safe to relax here: it only applies when {@code spring.h2.console.enabled=true} (the local
     * {@code dev} profile), the console stays restricted to {@code ROLE_ADMIN}, and H2 is excluded
     * from the production JAR. CSRF protection remains on for every other path.
     */
    @SuppressWarnings("java:S4502")
    private void configureDevH2ConsoleIfEnabled(HttpSecurity http, String h2ConsolePattern) throws Exception {
        if (!h2ConsoleEnabled) {
            return;
        }
        http.csrf(csrf -> csrf.ignoringRequestMatchers(h2ConsolePattern))
                .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin));
    }

    private void configureAuthenticationAndSessions(HttpSecurity http, RememberMeServices rememberMeServices,
                                                    SessionRegistry sessionRegistry) throws Exception {
        http.formLogin(form -> form
                        .loginPage(LOGIN_PAGE_PATH)
                        .defaultSuccessUrl("/", true)
                        .permitAll())
                .logout(SecurityConfig::configureLogout)
                .rememberMe(remember -> remember
                        .key(rememberMeKey)
                        .rememberMeServices(rememberMeServices))
                .sessionManagement(session -> session
                        .sessionFixation().migrateSession()
                        .maximumSessions(1)
                        .sessionRegistry(sessionRegistry)
                        .expiredUrl(LOGIN_PAGE_PATH + "?expired"));
    }

    private static void configureLogout(LogoutConfigurer<HttpSecurity> logout) {
        logout.logoutRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/logout"))
                .logoutSuccessUrl(LOGIN_PAGE_PATH + "?logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID", AbstractRememberMeServices.SPRING_SECURITY_REMEMBER_ME_COOKIE_KEY)
                .permitAll();
    }

    private void configureExceptionHandling(HttpSecurity http) throws Exception {
        http.exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, authEx) ->
                        forwardToErrorPage(req, res, HttpServletResponse.SC_UNAUTHORIZED, "Debes iniciar sesión"))
                .accessDeniedHandler((req, res, deniedEx) ->
                        forwardToErrorPage(req, res, HttpServletResponse.SC_FORBIDDEN, "Acceso denegado")));
    }

    private static void forwardToErrorPage(HttpServletRequest req, HttpServletResponse res, int status,
                                           String message) throws ServletException, IOException {
        req.setAttribute("errorCode", status);
        req.setAttribute("errorMessageLabel", message);
        req.getRequestDispatcher(ERROR_PAGE_PATH).forward(req, res);
    }
}
