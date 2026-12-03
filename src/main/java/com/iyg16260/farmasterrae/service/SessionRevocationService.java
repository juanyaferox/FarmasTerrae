package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.model.User;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Ends a user's HTTP sessions and deletes their persistent remember-me tokens after a security
 * relevant change (password, role, username or account deletion).
 */
@Service
public class SessionRevocationService {

    private final SessionRegistry sessionRegistry;
    private final PersistentTokenRepository persistentTokenRepository;

    public SessionRevocationService(SessionRegistry sessionRegistry,
                                    PersistentTokenRepository persistentTokenRepository) {
        this.sessionRegistry = sessionRegistry;
        this.persistentTokenRepository = persistentTokenRepository;
    }

    /** Expires every session and remember-me token of the user. */
    public void revokeAllSessions(User user) {
        revokeSessionsAndTokens(user, user.getUsername(), null);
    }

    /** Same as {@link #revokeAllSessions(User)}, also matching sessions and tokens of a previous username. */
    public void revokeAllSessions(User user, String previousUsername) {
        revokeSessionsAndTokens(user, previousUsername, null);
    }

    /** Expires every session of the user except {@code excludedSessionId}, and every remember-me token. */
    public void revokeOtherSessions(User user, String excludedSessionId) {
        revokeSessionsAndTokens(user, user.getUsername(), excludedSessionId);
    }

    private void revokeSessionsAndTokens(User user, String previousUsername, String excludedSessionId) {
        expireMatchingSessions(user, previousUsername, excludedSessionId);
        removeRememberMeTokens(previousUsername);
        if (!Objects.equals(previousUsername, user.getUsername())) {
            removeRememberMeTokens(user.getUsername());
        }
    }

    private void expireMatchingSessions(User user, String previousUsername, String excludedSessionId) {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (matchesUserPrincipal(principal, user, previousUsername)) {
                expirePrincipalSessions(principal, excludedSessionId);
            }
        }
    }

    private void expirePrincipalSessions(Object principal, String excludedSessionId) {
        for (SessionInformation session : sessionRegistry.getAllSessions(principal, false)) {
            if (!Objects.equals(session.getSessionId(), excludedSessionId)) {
                session.expireNow();
            }
        }
    }

    private void removeRememberMeTokens(String username) {
        if (username != null) {
            persistentTokenRepository.removeUserTokens(username);
        }
    }

    private static boolean matchesUserPrincipal(Object principal, User user, String previousUsername) {
        if (principal instanceof User sessionUser && user.getId() != null
                && Objects.equals(sessionUser.getId(), user.getId())) {
            return true;
        }
        return matchesUsername(principalName(principal), user, previousUsername);
    }

    private static String principalName(Object principal) {
        if (principal instanceof UserDetails details) {
            return details.getUsername();
        }
        return principal instanceof String name ? name : null;
    }

    private static boolean matchesUsername(String candidate, User user, String previousUsername) {
        return candidate != null
                && (Objects.equals(candidate, previousUsername) || Objects.equals(candidate, user.getUsername()));
    }
}
