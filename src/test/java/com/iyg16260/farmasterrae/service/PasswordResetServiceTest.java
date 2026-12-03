package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.dto.auth.FeedbackFormDTO;
import com.iyg16260.farmasterrae.dto.auth.ForgotPasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.ResetPasswordRequestDTO;
import com.iyg16260.farmasterrae.model.PasswordResetToken;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.PasswordResetTokenRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.support.TestCredentials;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class PasswordResetServiceTest {

    private static final long OWNER_ID = 5L;
    private static final long ISSUED_ID = 11L;
    private static final String OWNER_EMAIL = "member@example.com";
    private static final String NEW_HASH = "new-hash";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository resetTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private PasswordResetMailer passwordResetMailer;

    @Mock
    private SessionRevocationService sessionRevocationService;

    private PasswordResetService service;

    @BeforeEach
    void createService() {
        service = new PasswordResetService(userRepository, resetTokenRepository, passwordEncoder, passwordResetMailer,
                sessionRevocationService);
    }

    @Nested
    class ForgotPassword {

        @Test
        void unknownEmailGetsTheNeutralMessage() {
            when(userRepository.findByEmail(OWNER_EMAIL)).thenReturn(Optional.empty());

            assertNeutral(service.requestPasswordReset(request(OWNER_EMAIL)));
            verifyNoInteractions(resetTokenRepository, passwordResetMailer);
        }

        @Test
        void missingEmailIsLookedUpAsBlankAndGetsTheNeutralMessage() {
            assertNeutral(service.requestPasswordReset(request(null)));
            verify(userRepository).findByEmail("");
            verifyNoInteractions(resetTokenRepository, passwordResetMailer);
        }

        @Test
        void knownEmailStoresAHashedLinkSendsItAndDiscardsOlderLinks() {
            User owner = givenOwner();
            givenSaveAssigns(ISSUED_ID);
            Instant before = Instant.now();

            assertNeutral(service.requestPasswordReset(request(" Member@Example.COM ")));

            PasswordResetToken issued = savedToken();
            ArgumentCaptor<String> rawToken = ArgumentCaptor.forClass(String.class);
            verify(passwordResetMailer).sendResetLink(eq(owner), rawToken.capture());
            assertThat(issued.getTokenHash()).isEqualTo(ResetTokenUtils.hashToken(rawToken.getValue()));
            assertThat(issued.getUser()).isSameAs(owner);
            assertThat(issued.getCreatedAt()).isBetween(before, Instant.now());
            assertThat(Duration.between(issued.getCreatedAt(), issued.getExpiresAt())).isEqualTo(ResetTokenUtils.LINK_LIFETIME);
            verify(resetTokenRepository).deleteByUserIdAndUsedAtIsNullAndIdNot(OWNER_ID, ISSUED_ID);
        }

        @Test
        void savedLinkWithoutIdSkipsTheCleanupOfOlderLinks() {
            givenOwner();
            givenSaveAssigns(null);

            assertNeutral(service.requestPasswordReset(request(OWNER_EMAIL)));

            verify(resetTokenRepository, never()).deleteByUserIdAndUsedAtIsNullAndIdNot(anyLong(), anyLong());
        }

        @Test
        void mailFailureDiscardsTheNewLinkAndNeverLogsTheEmail(CapturedOutput output) {
            User owner = givenOwner();
            givenSaveAssigns(ISSUED_ID);
            doThrow(new MailSendException(OWNER_EMAIL)).when(passwordResetMailer).sendResetLink(eq(owner), anyString());

            assertNeutral(service.requestPasswordReset(request(OWNER_EMAIL)));

            verify(resetTokenRepository).deleteById(ISSUED_ID);
            verify(resetTokenRepository, never()).deleteByUserIdAndUsedAtIsNullAndIdNot(anyLong(), anyLong());
            assertThat(output).contains("Password reset link could not be sent").doesNotContain(OWNER_EMAIL);
        }

        @Test
        void mailFailureWithoutSavedIdHasNothingToDiscard() {
            User owner = givenOwner();
            givenSaveAssigns(null);
            doThrow(new MailSendException("down")).when(passwordResetMailer).sendResetLink(eq(owner), anyString());

            assertNeutral(service.requestPasswordReset(request(OWNER_EMAIL)));

            verify(resetTokenRepository, never()).deleteById(anyLong());
        }

        @Test
        void failedDiscardIsSwallowed() {
            User owner = givenOwner();
            givenSaveAssigns(ISSUED_ID);
            doThrow(new MailSendException("down")).when(passwordResetMailer).sendResetLink(eq(owner), anyString());
            doThrow(new DataAccessResourceFailureException("db down")).when(resetTokenRepository).deleteById(ISSUED_ID);

            assertNeutral(service.requestPasswordReset(request(OWNER_EMAIL)));
        }

        private User givenOwner() {
            User owner = owner();
            when(userRepository.findByEmail(OWNER_EMAIL)).thenReturn(Optional.of(owner));
            return owner;
        }

        private void givenSaveAssigns(Long id) {
            when(resetTokenRepository.save(any(PasswordResetToken.class))).thenAnswer(invocation -> {
                PasswordResetToken saved = invocation.getArgument(0);
                ReflectionTestUtils.setField(saved, "id", id);
                return saved;
            });
        }

        private PasswordResetToken savedToken() {
            ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
            verify(resetTokenRepository).save(saved.capture());
            return saved.getValue();
        }

        private static ForgotPasswordRequestDTO request(String email) {
            ForgotPasswordRequestDTO request = new ForgotPasswordRequestDTO();
            request.setEmail(email);
            return request;
        }

        private static void assertNeutral(ForgotPasswordRequestDTO result) {
            assertFeedback(result, FeedbackFormDTO.SUCCESS_TYPE, AuthMessages.NEUTRAL_RESET_REQUEST);
        }
    }

    @Nested
    class ResetTokenValidation {

        private final String rawToken = ResetTokenUtils.generateRawToken();

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        void blankValuesAreNeverUsable(String blank) {
            assertThat(service.isResetTokenUsable(blank)).isFalse();
            verifyNoInteractions(resetTokenRepository);
        }

        @Test
        void unknownValuesAreNotUsable() {
            when(resetTokenRepository.findByTokenHash(ResetTokenUtils.hashToken(rawToken))).thenReturn(Optional.empty());

            assertThat(service.isResetTokenUsable(rawToken)).isFalse();
        }

        @Test
        void freshValuesAreUsable() {
            givenStored(activeToken(rawToken));

            assertThat(service.isResetTokenUsable(rawToken)).isTrue();
        }

        @Test
        void usedValuesAreNotUsable() {
            givenStored(usedToken(rawToken));

            assertThat(service.isResetTokenUsable(rawToken)).isFalse();
        }

        @Test
        void expiredValuesAreNotUsable() {
            givenStored(expiredToken(rawToken));

            assertThat(service.isResetTokenUsable(rawToken)).isFalse();
        }

        private void givenStored(PasswordResetToken stored) {
            when(resetTokenRepository.findByTokenHash(ResetTokenUtils.hashToken(rawToken))).thenReturn(Optional.of(stored));
        }
    }

    @Nested
    class ResetPassword {

        private final String rawToken = ResetTokenUtils.generateRawToken();
        private final String newInput = TestCredentials.validCredential();

        static Stream<Arguments> invalidCredentialPairs() {
            String valid = TestCredentials.validCredential();
            String weak = TestCredentials.tooShort();
            return Stream.of(
                    Arguments.of(null, null, AuthMessages.POLICY_VIOLATION),
                    Arguments.of(weak, weak, AuthMessages.POLICY_VIOLATION),
                    Arguments.of(valid, TestCredentials.validCredential(), AuthMessages.CONFIRMATION_MISMATCH));
        }

        @ParameterizedTest
        @MethodSource("invalidCredentialPairs")
        void rejectsCredentialsThatBreakThePolicy(String candidate, String confirmation, String expectedMessage) {
            ResetPasswordRequestDTO request = request(rawToken, candidate, confirmation);

            assertFeedback(service.resetPassword(request), FeedbackFormDTO.ERROR_TYPE, expectedMessage);
            verifyNoInteractions(resetTokenRepository, userRepository, passwordEncoder, sessionRevocationService);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        void rejectsMissingLinks(String blank) {
            ResetPasswordRequestDTO request = request(blank, newInput, newInput);

            assertInvalidLink(service.resetPassword(request));
            verifyNoInteractions(resetTokenRepository);
        }

        /** {@code null} stands for a link that was never issued. */
        static Stream<PasswordResetToken> unusableLinks() {
            return Stream.of(null, usedToken("used"), expiredToken("expired"));
        }

        @ParameterizedTest
        @MethodSource("unusableLinks")
        void rejectsUnknownUsedOrExpiredLinks(PasswordResetToken stored) {
            when(resetTokenRepository.findByTokenHashForUpdate(ResetTokenUtils.hashToken(rawToken)))
                    .thenReturn(Optional.ofNullable(stored));

            assertInvalidLink(service.resetPassword(request(rawToken, newInput, newInput)));
            verifyNoInteractions(userRepository, passwordEncoder, sessionRevocationService);
        }

        @Test
        void rejectsLinksWhoseOwnerNoLongerExists() {
            givenLockedToken(activeToken(rawToken));
            when(userRepository.findById(OWNER_ID)).thenReturn(Optional.empty());

            assertInvalidLink(service.resetPassword(request(rawToken, newInput, newInput)));
            verifyNoInteractions(passwordEncoder, sessionRevocationService);
        }

        @Test
        void resetsTheCredentialConsumesTheLinkAndRevokesEverySession() {
            PasswordResetToken stored = givenLockedToken(activeToken(rawToken));
            User owner = givenOwnerById();
            when(passwordEncoder.encode(newInput)).thenReturn(NEW_HASH);

            ResetPasswordRequestDTO result = service.resetPassword(request(rawToken, newInput, newInput));

            assertFeedback(result, FeedbackFormDTO.SUCCESS_TYPE, AuthMessages.RESET_COMPLETED);
            assertThat(owner.getPassword()).isEqualTo(NEW_HASH);
            assertThat(stored.getUsedAt()).isNotNull();
            verify(userRepository).save(owner);
            verify(resetTokenRepository).save(stored);
            verify(resetTokenRepository).deleteByUserIdAndUsedAtIsNull(OWNER_ID);
            verify(sessionRevocationService).revokeAllSessions(owner);
        }

        @Test
        void aLinkCanOnlyBeUsedOnce() {
            givenLockedToken(activeToken(rawToken));
            givenOwnerById();
            when(passwordEncoder.encode(newInput)).thenReturn(NEW_HASH);
            service.resetPassword(request(rawToken, newInput, newInput));

            ResetPasswordRequestDTO replay = service.resetPassword(request(rawToken, newInput, newInput));

            assertInvalidLink(replay);
            verify(passwordEncoder, times(1)).encode(newInput);
        }

        private PasswordResetToken givenLockedToken(PasswordResetToken stored) {
            when(resetTokenRepository.findByTokenHashForUpdate(ResetTokenUtils.hashToken(rawToken)))
                    .thenReturn(Optional.of(stored));
            return stored;
        }

        private User givenOwnerById() {
            User owner = owner();
            when(userRepository.findById(OWNER_ID)).thenReturn(Optional.of(owner));
            return owner;
        }

        private static ResetPasswordRequestDTO request(String rawToken, String candidate, String confirmation) {
            ResetPasswordRequestDTO request = ResetPasswordRequestDTO.forToken(rawToken);
            request.setNewPassword(candidate);
            request.setConfirmPassword(confirmation);
            return request;
        }

        private static void assertInvalidLink(ResetPasswordRequestDTO result) {
            assertFeedback(result, FeedbackFormDTO.ERROR_TYPE, AuthMessages.INVALID_OR_EXPIRED_LINK);
        }
    }

    private static PasswordResetToken activeToken(String rawToken) {
        return PasswordResetToken.issue(owner(), ResetTokenUtils.hashToken(rawToken), Instant.now(),
                ResetTokenUtils.LINK_LIFETIME);
    }

    private static PasswordResetToken usedToken(String rawToken) {
        PasswordResetToken used = activeToken(rawToken);
        used.markUsedAt(Instant.now());
        return used;
    }

    private static PasswordResetToken expiredToken(String rawToken) {
        Instant issuedAt = Instant.now().minus(ResetTokenUtils.LINK_LIFETIME).minusSeconds(60);
        return PasswordResetToken.issue(owner(), ResetTokenUtils.hashToken(rawToken), issuedAt,
                ResetTokenUtils.LINK_LIFETIME);
    }

    private static User owner() {
        User owner = new User();
        owner.setId(OWNER_ID);
        owner.setUsername("member");
        owner.setEmail(OWNER_EMAIL);
        return owner;
    }

    private static void assertFeedback(FeedbackFormDTO form, String expectedType, String expectedMessage) {
        assertThat(form)
                .extracting(FeedbackFormDTO::getMessageType, FeedbackFormDTO::getMessage)
                .containsExactly(expectedType, expectedMessage);
    }
}
