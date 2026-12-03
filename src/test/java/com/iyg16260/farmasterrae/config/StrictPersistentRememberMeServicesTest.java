package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class StrictPersistentRememberMeServicesTest {

    private static final String[] SERIES_AND_VALUE = {"series", "value"};
    private static final int ONE_WEEK = 604_800;

    private final StrictPersistentRememberMeServices services = new StrictPersistentRememberMeServices(
            TestCredentials.secretKeyOfLength(SecurityConfig.MIN_KEY_LENGTH),
            mock(UserDetailsService.class), mock(PersistentTokenRepository.class));

    @Test
    void cookieIsHttpOnlyStrictAndScopedToTheRootPath() {
        String cookie = writeCookie(new MockHttpServletRequest(), ONE_WEEK);

        assertThat(cookie)
                .startsWith("remember-me=")
                .contains("Path=/;", "Max-Age=" + ONE_WEEK, "HttpOnly", "SameSite=Strict")
                .doesNotContain("Secure");
    }

    @Test
    void cookieIsScopedToANonEmptyContextPath() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/shop");

        assertThat(writeCookie(request, ONE_WEEK)).contains("Path=/shop;");
    }

    @Test
    void cookieIsSecureOverHttps() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(true);

        assertThat(writeCookie(request, ONE_WEEK)).contains("Secure");
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, -100})
    void negativeMaxAgeProducesASessionCookie(int maxAge) {
        assertThat(writeCookie(new MockHttpServletRequest(), maxAge))
                .doesNotContain("Max-Age")
                .contains("HttpOnly", "SameSite=Strict");
    }

    private String writeCookie(MockHttpServletRequest request, int maxAge) {
        MockHttpServletResponse response = new MockHttpServletResponse();
        services.setCookie(SERIES_AND_VALUE, maxAge, request, response);
        return response.getHeader(HttpHeaders.SET_COOKIE);
    }
}
