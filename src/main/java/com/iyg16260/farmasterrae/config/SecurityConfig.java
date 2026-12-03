package com.iyg16260.farmasterrae.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.StringUtils;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String ADMIN_ROLE = "ADMIN";
    private static final String USER_ROLE = "USER";

    /** Only the dev profile enables the H2 console (H2 is not even on the production classpath). */
    private final boolean h2ConsoleEnabled;
    private final String h2ConsolePath;
    private final String securityKey;

    public SecurityConfig(
            @Value("${spring.h2.console.enabled:false}") boolean h2ConsoleEnabled,
            @Value("${spring.h2.console.path:/h2-console}") String h2ConsolePath,
            @Value("${app.security}") String securityKey) {
        this.h2ConsoleEnabled = h2ConsoleEnabled;
        this.h2ConsolePath = h2ConsolePath;
        this.securityKey = securityKey;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   UserDetailsService userDetailsService) throws Exception {
        String h2ConsolePattern = h2ConsolePattern();
        http
                .userDetailsService(userDetailsService)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/admin/**").hasRole(ADMIN_ROLE)
                        // Never public, whichever profile enables the console
                        .requestMatchers(h2ConsolePattern).hasRole(ADMIN_ROLE)
                        .requestMatchers("/user/**").hasAnyRole(USER_ROLE, ADMIN_ROLE)
                        .requestMatchers("/auth/changePassword/**").authenticated()
                        .requestMatchers("/order/**").authenticated()
                        .anyRequest().permitAll()
                );
        configureDevH2ConsoleIfEnabled(http, h2ConsolePattern);
        http.formLogin(form -> form
                        .loginPage("/auth")  // Configuramos la URL de la página de login personalizada
                        .defaultSuccessUrl("/", true)
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/auth?logout")
                        .logoutRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/logout"))
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID", "remember-me")
                        .permitAll()
                )
                .rememberMe(remember -> remember
                        .key(securityKey)  // Clave para cifrar las cookies de remember-me
                        .tokenValiditySeconds(604800)  // 7 días
                        .userDetailsService(userDetailsService)
                )
                .sessionManagement(session -> session
                        .sessionFixation().migrateSession()  // Migra a la nueva sesión después de autenticación
                        .maximumSessions(1).expiredUrl("/auth?expired")  // Expira sesiones viejas
                )
                .exceptionHandling(ex -> ex
                        // para 401:
                        .authenticationEntryPoint((req, res, authEx) -> {
                            req.setAttribute("errorCode", 401);
                            req.setAttribute("errorMessageLabel", "Debes iniciar sesión");
                            req.getRequestDispatcher("/common/error").forward(req, res);
                        })
                        // para 403:
                        .accessDeniedHandler((req, res, deniedEx) -> {
                            req.setAttribute("errorCode", 403);
                            req.setAttribute("errorMessageLabel", "Acceso denegado");
                            req.getRequestDispatcher("/common/error").forward(req, res);
                        })
                );
        return http.build();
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
}
