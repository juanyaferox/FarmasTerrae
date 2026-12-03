package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SessionRevocationServiceTest {

    private final SessionRegistryImpl sessionRegistry = new SessionRegistryImpl();
    private final PersistentTokenRepository persistentTokenRepository = mock(PersistentTokenRepository.class);
    private final SessionRevocationService service =
            new SessionRevocationService(sessionRegistry, persistentTokenRepository);

    @Test
    void revokeAllSessionsExpiresEverySessionAndRememberMeToken() {
        User alice = user(3L, "alice");
        sessionRegistry.registerNewSession("session-one", alice);
        sessionRegistry.registerNewSession("session-two", alice);

        service.revokeAllSessions(alice);

        assertThat(isExpired("session-one")).isTrue();
        assertThat(isExpired("session-two")).isTrue();
        verify(persistentTokenRepository).removeUserTokens("alice");
        verifyNoMoreInteractions(persistentTokenRepository);
    }

    @Test
    void renamedUserLosesSessionsAndTokensOfBothUsernames() {
        sessionRegistry.registerNewSession("by-id", user(3L, "old_name"));
        User renamed = user(3L, "new_name");

        service.revokeAllSessions(renamed, "old_name");

        assertThat(isExpired("by-id")).isTrue();
        verify(persistentTokenRepository).removeUserTokens("old_name");
        verify(persistentTokenRepository).removeUserTokens("new_name");
    }

    @Test
    void principalsAreMatchedByPreviousOrCurrentUsername() {
        sessionRegistry.registerNewSession("previous-name", "old_name");
        sessionRegistry.registerNewSession("current-name", "new_name");
        sessionRegistry.registerNewSession("user-details", springUser("new_name"));

        service.revokeAllSessions(user(3L, "new_name"), "old_name");

        assertThat(isExpired("previous-name")).isTrue();
        assertThat(isExpired("current-name")).isTrue();
        assertThat(isExpired("user-details")).isTrue();
    }

    @Test
    void revokeOtherSessionsKeepsTheExcludedSession() {
        User alice = user(3L, "alice");
        sessionRegistry.registerNewSession("current", alice);
        sessionRegistry.registerNewSession("other", alice);

        service.revokeOtherSessions(alice, "current");

        assertThat(isExpired("current")).isFalse();
        assertThat(isExpired("other")).isTrue();
        verify(persistentTokenRepository).removeUserTokens("alice");
    }

    @Test
    void unrelatedPrincipalsAreUntouched() {
        sessionRegistry.registerNewSession("other-user", user(4L, "bob"));
        sessionRegistry.registerNewSession("other-name", "carol");
        sessionRegistry.registerNewSession("other-details", springUser("dave"));
        sessionRegistry.registerNewSession("unknown-type", 42);

        service.revokeAllSessions(user(3L, "alice"));

        assertThat(isExpired("other-user")).isFalse();
        assertThat(isExpired("other-name")).isFalse();
        assertThat(isExpired("other-details")).isFalse();
        assertThat(isExpired("unknown-type")).isFalse();
    }

    @Test
    void usersWithoutIdOrUsernameNeverMatchAndSkipTokenRemoval() {
        sessionRegistry.registerNewSession("transient", user(null, "erin"));

        service.revokeAllSessions(user(null, null), null);

        assertThat(isExpired("transient")).isFalse();
        verifyNoInteractions(persistentTokenRepository);
    }

    private boolean isExpired(String sessionId) {
        return sessionRegistry.getSessionInformation(sessionId).isExpired();
    }

    private static User user(Long id, String username) {
        Profile profile = new Profile();
        profile.setType("USER");
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setProfile(profile);
        return user;
    }

    /** A principal that is not our {@link User} entity, as other authentication mechanisms may register. */
    private static UserDetails springUser(String username) {
        UserDetails details = mock(UserDetails.class);
        when(details.getUsername()).thenReturn(username);
        return details;
    }
}
