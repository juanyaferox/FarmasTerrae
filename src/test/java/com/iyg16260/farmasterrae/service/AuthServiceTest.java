package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.dto.auth.ChangePasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.FeedbackFormDTO;
import com.iyg16260.farmasterrae.dto.auth.RegisterFormDTO;
import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.PasswordResetTokenRepository;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.support.TestCredentials;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final long ACCOUNT_ID = 5L;
    private static final String STORED_HASH = "stored-hash";
    private static final String NEW_HASH = "new-hash";
    private static final String SESSION_ID = "session-1";

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private PasswordResetTokenRepository resetTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private SessionRevocationService sessionRevocationService;

    private AuthService authService;

    @BeforeEach
    void createService() {
        authService = new AuthService(userRepository, profileRepository, resetTokenRepository, passwordEncoder,
                sessionRevocationService);
    }

    @Nested
    class Registration {

        private final String credential = TestCredentials.validCredential();

        @Test
        void storesANormalizedUserWithAnEncodedCredentialAndTheUserProfile() {
            Profile userProfile = new Profile();
            userProfile.setType("USER");
            when(profileRepository.findByType("USER")).thenReturn(userProfile);
            when(passwordEncoder.encode(credential)).thenReturn(NEW_HASH);

            authService.registerUser(form(" New_User ", " New@Example.COM ", credential, credential));

            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(userRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue())
                    .extracting(User::getUsername, User::getEmail, User::getPassword, User::getProfile,
                            User::getFullName, User::getPhone)
                    .containsExactly("new_user", "new@example.com", NEW_HASH, userProfile, "Full Name", "600000000");
        }

        static Stream<Arguments> rejectedPairs() {
            String valid = TestCredentials.validCredential();
            String weak = TestCredentials.withoutUppercase();
            return Stream.of(
                    Arguments.of(null, null, AuthMessages.POLICY_VIOLATION),
                    Arguments.of(weak, weak, AuthMessages.POLICY_VIOLATION),
                    Arguments.of(valid, TestCredentials.validCredential(), AuthMessages.CONFIRMATION_MISMATCH));
        }

        @ParameterizedTest
        @MethodSource("rejectedPairs")
        void rejectsCredentialsThatBreakThePolicy(String candidate, String confirmation, String expectedReason) {
            RegisterFormDTO form = form("new_user", "new@example.com", candidate, confirmation);

            assertThatThrownBy(() -> authService.registerUser(form))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.BAD_REQUEST)
                    .hasFieldOrPropertyWithValue("reason", expectedReason);
            verifyNoInteractions(userRepository, passwordEncoder);
        }

        @Test
        void takenUsernameIsAConflict() {
            when(userRepository.existsByUsername("new_user")).thenReturn(true);
            RegisterFormDTO form = form("new_user", "new@example.com", credential, credential);

            assertThatThrownBy(() -> authService.registerUser(form))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.CONFLICT)
                    .hasFieldOrPropertyWithValue("reason", AuthMessages.USERNAME_TAKEN);
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        void takenEmailIsAConflict() {
            when(userRepository.existsByEmail("new@example.com")).thenReturn(true);
            RegisterFormDTO form = form("new_user", "new@example.com", credential, credential);

            assertThatThrownBy(() -> authService.registerUser(form))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.CONFLICT)
                    .hasFieldOrPropertyWithValue("reason", AuthMessages.EMAIL_TAKEN);
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        void uniqueConstraintRaceIsAConflict() {
            DataIntegrityViolationException duplicate = new DataIntegrityViolationException("duplicate key");
            when(userRepository.saveAndFlush(any(User.class))).thenThrow(duplicate);
            RegisterFormDTO form = form("new_user", "new@example.com", credential, credential);

            assertThatThrownBy(() -> authService.registerUser(form))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.CONFLICT)
                    .hasFieldOrPropertyWithValue("reason", AuthMessages.IDENTITY_TAKEN)
                    .hasCause(duplicate);
        }

        private static RegisterFormDTO form(String username, String email, String candidate, String confirmation) {
            RegisterFormDTO form = new RegisterFormDTO();
            form.setUsername(username);
            form.setEmail(email);
            form.setFullName("Full Name");
            form.setPhone("600000000");
            form.setPassword(candidate);
            form.setConfirmPassword(confirmation);
            return form;
        }
    }

    @Nested
    class ChangePassword {

        private final String currentInput = TestCredentials.validCredential();
        private final String newInput = TestCredentials.validCredential();

        @Test
        void reloadsTheAccountChangesItAndRevokesOtherSessions() {
            User stalePrincipal = account(STORED_HASH);
            User freshAccount = givenFreshAccount(STORED_HASH);
            when(passwordEncoder.matches(currentInput, STORED_HASH)).thenReturn(true);
            when(passwordEncoder.encode(newInput)).thenReturn(NEW_HASH);

            ChangePasswordRequestDTO result = authService.changePassword(request(), stalePrincipal, SESSION_ID);

            assertThat(freshAccount.getPassword()).isEqualTo(NEW_HASH);
            assertThat(stalePrincipal.getPassword()).isEqualTo(STORED_HASH);
            verify(userRepository).save(freshAccount);
            verify(resetTokenRepository).deleteByUserIdAndUsedAtIsNull(ACCOUNT_ID);
            verify(sessionRevocationService).revokeOtherSessions(freshAccount, SESSION_ID);
            assertFeedback(result, FeedbackFormDTO.SUCCESS_TYPE, AuthMessages.CHANGE_COMPLETED);
        }

        @Test
        void missingPrincipalIsRejected() {
            ChangePasswordRequestDTO result = authService.changePassword(request(), null, SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.ACCOUNT_NOT_IDENTIFIED);
            verifyNoInteractions(userRepository);
        }

        @Test
        void principalWithoutIdIsRejected() {
            ChangePasswordRequestDTO result = authService.changePassword(request(), new User(), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.ACCOUNT_NOT_IDENTIFIED);
            verifyNoInteractions(userRepository);
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 1, 2})
        void everyFieldIsRequired(int missingField) {
            ChangePasswordRequestDTO request = request();
            clearField(request, missingField);

            ChangePasswordRequestDTO result = authService.changePassword(request, account(STORED_HASH), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.ALL_FIELDS_REQUIRED);
            verifyNoInteractions(userRepository);
        }

        @Test
        void weakNewValueIsRejected() {
            ChangePasswordRequestDTO request = request();
            String weak = TestCredentials.withoutLowercase();
            request.setNewPassword(weak);
            request.setConfirmPassword(weak);

            ChangePasswordRequestDTO result = authService.changePassword(request, account(STORED_HASH), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.POLICY_VIOLATION);
            verifyNoInteractions(userRepository);
        }

        @Test
        void mismatchedConfirmationIsRejected() {
            ChangePasswordRequestDTO request = request();
            request.setConfirmPassword(TestCredentials.validCredential());

            ChangePasswordRequestDTO result = authService.changePassword(request, account(STORED_HASH), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.CONFIRMATION_MISMATCH);
            verifyNoInteractions(userRepository);
        }

        @Test
        void deletedOrMissingAccountIsRejected() {
            when(userRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());

            ChangePasswordRequestDTO result = authService.changePassword(request(), account(STORED_HASH), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.ACCOUNT_NOT_IDENTIFIED);
            verifyNoInteractions(passwordEncoder, sessionRevocationService);
        }

        @Test
        void accountWithoutStoredHashIsRejected() {
            givenFreshAccount(null);

            ChangePasswordRequestDTO result = authService.changePassword(request(), account(STORED_HASH), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.CURRENT_INPUT_INCORRECT);
            verifyNoInteractions(passwordEncoder, sessionRevocationService);
        }

        @Test
        void wrongCurrentValueIsRejected() {
            User freshAccount = givenFreshAccount(STORED_HASH);
            when(passwordEncoder.matches(currentInput, STORED_HASH)).thenReturn(false);

            ChangePasswordRequestDTO result = authService.changePassword(request(), account(STORED_HASH), SESSION_ID);

            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.CURRENT_INPUT_INCORRECT);
            assertThat(freshAccount.getPassword()).isEqualTo(STORED_HASH);
            verify(passwordEncoder, never()).encode(anyString());
            verify(userRepository, never()).save(any());
            verifyNoInteractions(resetTokenRepository, sessionRevocationService);
        }

        private User givenFreshAccount(String storedHash) {
            User freshAccount = account(storedHash);
            when(userRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(freshAccount));
            return freshAccount;
        }

        private ChangePasswordRequestDTO request() {
            ChangePasswordRequestDTO request = new ChangePasswordRequestDTO();
            request.setCurrentPassword(currentInput);
            request.setNewPassword(newInput);
            request.setConfirmPassword(newInput);
            return request;
        }

        private static void clearField(ChangePasswordRequestDTO request, int field) {
            switch (field) {
                case 0 -> request.setCurrentPassword(null);
                case 1 -> request.setNewPassword(null);
                default -> request.setConfirmPassword(null);
            }
        }

        private static User account(String storedHash) {
            User user = new User();
            user.setId(ACCOUNT_ID);
            user.setUsername("member");
            user.setPassword(storedHash);
            return user;
        }
    }

    private static void assertFeedback(FeedbackFormDTO form, String expectedType, String expectedMessage) {
        assertThat(form)
                .extracting(FeedbackFormDTO::getMessageType, FeedbackFormDTO::getMessage)
                .containsExactly(expectedType, expectedMessage);
    }
}
