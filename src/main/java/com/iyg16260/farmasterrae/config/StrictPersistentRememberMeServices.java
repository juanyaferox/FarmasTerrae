package com.iyg16260.farmasterrae.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.util.StringUtils;

/**
 * Persistent (series/token) remember-me cookies that are always {@code HttpOnly} and
 * {@code SameSite=Strict}, and {@code Secure} whenever the request arrived over HTTPS.
 */
public class StrictPersistentRememberMeServices extends PersistentTokenBasedRememberMeServices {

    private static final String SAME_SITE_STRICT = "Strict";
    private static final String ROOT_PATH = "/";

    public StrictPersistentRememberMeServices(String key, UserDetailsService userDetailsService,
                                              PersistentTokenRepository tokenRepository) {
        super(key, userDetailsService, tokenRepository);
    }

    @Override
    protected void setCookie(String[] tokens, int maxAge, HttpServletRequest request, HttpServletResponse response) {
        ResponseCookie cookie = buildRememberMeCookie(encodeCookie(tokens), maxAge, request);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private ResponseCookie buildRememberMeCookie(String value, int maxAge, HttpServletRequest request) {
        ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from(getCookieName(), value)
                .path(resolveCookiePath(request))
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite(SAME_SITE_STRICT);
        if (maxAge >= 0) {
            cookie.maxAge(maxAge);
        }
        return cookie.build();
    }

    private static String resolveCookiePath(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        return StringUtils.hasLength(contextPath) ? contextPath : ROOT_PATH;
    }
}
