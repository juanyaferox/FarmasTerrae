package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AdminBootstrapRunnerTest {

    private static final String USERNAME = "root_admin";
    private static final String EMAIL = "root.admin@example.com";
    private static final String VALID_BOOTSTRAP_INPUT = TestCredentials.validCredential();
    private static final String ENCODED_VALUE = "encoded-value";
    private static final String SKIPPED = "Admin bootstrap skipped";

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void createsTheInitialAdminWhenConfiguredAndNoAdminExists(CapturedOutput output) {
        givenNoAdminAndASeededProfile();
        when(passwordEncoder.encode(VALID_BOOTSTRAP_INPUT)).thenReturn(ENCODED_VALUE);

        runner(" Root_Admin ", " Root.Admin@Example.com ", VALID_BOOTSTRAP_INPUT)
                .run(new DefaultApplicationArguments());

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo(USERNAME);
        assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getValue().getPassword()).isEqualTo(ENCODED_VALUE);
        assertThat(saved.getValue().getProfile().getType()).isEqualTo(AdminBootstrapRunner.ADMIN_PROFILE);
        assertThat(output).contains("created the initial ADMIN account")
                .doesNotContain(VALID_BOOTSTRAP_INPUT)
                .doesNotContain(EMAIL)
                .doesNotContain(USERNAME);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void staysSilentWhenNothingIsConfigured(String value, CapturedOutput output) {
        assertThat(runner(value, value, value).bootstrapAdmin()).isFalse();

        verifyNoInteractions(userRepository, profileRepository, passwordEncoder);
        assertThat(output).doesNotContain(SKIPPED);
    }

    static Stream<Arguments> incompleteSettings() {
        return Stream.of(
                Arguments.of(USERNAME, "", ""),
                Arguments.of("", EMAIL, VALID_BOOTSTRAP_INPUT),
                Arguments.of("", "", VALID_BOOTSTRAP_INPUT),
                Arguments.of("   ", EMAIL, VALID_BOOTSTRAP_INPUT),
                Arguments.of(USERNAME, "", VALID_BOOTSTRAP_INPUT),
                Arguments.of(USERNAME, EMAIL, "   "),
                Arguments.of(USERNAME, EMAIL, null));
    }

    @ParameterizedTest
    @MethodSource("incompleteSettings")
    void warnsWhenOnlySomeSettingsArePresent(String username, String email, String bootstrapInput,
                                             CapturedOutput output) {
        assertThat(runner(username, email, bootstrapInput).bootstrapAdmin()).isFalse();

        verifyNoInteractions(userRepository, profileRepository, passwordEncoder);
        assertThat(output).contains(SKIPPED).contains(AdminBootstrapRunner.INCOMPLETE_SETTINGS_REASON);
    }

    @Test
    void skipsWhenAnAdminAlreadyExists(CapturedOutput output) {
        when(userRepository.findAllByProfileType(AdminBootstrapRunner.ADMIN_PROFILE)).thenReturn(List.of(new User()));

        assertThat(validRunner().bootstrapAdmin()).isFalse();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(profileRepository, passwordEncoder);
        assertThat(output).contains("an ADMIN account already exists");
    }

    @Test
    void skipsWhenTheAdminProfileHasNotBeenSeeded(CapturedOutput output) {
        when(userRepository.findAllByProfileType(AdminBootstrapRunner.ADMIN_PROFILE)).thenReturn(List.of());
        when(profileRepository.findByType(AdminBootstrapRunner.ADMIN_PROFILE)).thenReturn(null);

        assertThat(validRunner().bootstrapAdmin()).isFalse();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
        assertThat(output).contains(AdminBootstrapRunner.MISSING_ADMIN_PROFILE_REASON);
    }

    @Test
    void skipsWhenTheUsernameIsAlreadyTaken(CapturedOutput output) {
        givenNoAdminAndASeededProfile();
        when(userRepository.existsByUsername(USERNAME)).thenReturn(true);

        assertThat(validRunner().bootstrapAdmin()).isFalse();

        verify(userRepository, never()).existsByEmail(any());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
        assertThat(output).contains(AdminBootstrapRunner.IDENTITY_TAKEN_REASON);
    }

    @Test
    void skipsWhenTheEmailIsAlreadyTaken(CapturedOutput output) {
        givenNoAdminAndASeededProfile();
        when(userRepository.existsByUsername(USERNAME)).thenReturn(false);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThat(validRunner().bootstrapAdmin()).isFalse();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
        assertThat(output).contains(AdminBootstrapRunner.IDENTITY_TAKEN_REASON);
    }

    static Stream<Arguments> invalidSettings() {
        return Stream.of(
                Arguments.of("ab", EMAIL, VALID_BOOTSTRAP_INPUT, AdminBootstrapRunner.INVALID_USERNAME_REASON),
                Arguments.of("root admin", EMAIL, VALID_BOOTSTRAP_INPUT, AdminBootstrapRunner.INVALID_USERNAME_REASON),
                Arguments.of(USERNAME, "not-an-email", VALID_BOOTSTRAP_INPUT, AdminBootstrapRunner.INVALID_EMAIL_REASON),
                Arguments.of(USERNAME, EMAIL, TestCredentials.tooShort(), AdminBootstrapRunner.POLICY_VIOLATION_REASON),
                Arguments.of(USERNAME, EMAIL, TestCredentials.withoutUppercase(),
                        AdminBootstrapRunner.POLICY_VIOLATION_REASON),
                Arguments.of(USERNAME, EMAIL, TestCredentials.withoutDigit(), AdminBootstrapRunner.POLICY_VIOLATION_REASON),
                Arguments.of(USERNAME, EMAIL, TestCredentials.tooLong(), AdminBootstrapRunner.POLICY_VIOLATION_REASON));
    }

    @ParameterizedTest
    @MethodSource("invalidSettings")
    void rejectsInvalidSettingsWithoutLoggingThem(String username, String email, String bootstrapInput,
                                                  String expectedReason, CapturedOutput output) {
        when(userRepository.findAllByProfileType(AdminBootstrapRunner.ADMIN_PROFILE)).thenReturn(List.of());

        assertThat(runner(username, email, bootstrapInput).bootstrapAdmin()).isFalse();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(profileRepository, passwordEncoder);
        assertThat(output).contains(SKIPPED).contains(expectedReason).doesNotContain(bootstrapInput);
    }

    @Test
    void reportsAConflictInsteadOfFailingStartup(CapturedOutput output) {
        givenNoAdminAndASeededProfile();
        when(passwordEncoder.encode(VALID_BOOTSTRAP_INPUT)).thenReturn(ENCODED_VALUE);
        when(userRepository.save(any(User.class))).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThat(validRunner().bootstrapAdmin()).isFalse();

        assertThat(output).contains(AdminBootstrapRunner.STORAGE_CONFLICT_REASON)
                .doesNotContain(VALID_BOOTSTRAP_INPUT);
    }

    @Test
    void runsAfterTheLiquibaseSeed() {
        assertThat(AdminBootstrapRunner.RUNNER_ORDER).isGreaterThan(LiquibaseRunnerConfig.RUNNER_ORDER);
    }

    private AdminBootstrapRunner validRunner() {
        return runner(USERNAME, EMAIL, VALID_BOOTSTRAP_INPUT);
    }

    private AdminBootstrapRunner runner(String username, String email, String bootstrapInput) {
        return new AdminBootstrapRunner(userRepository, profileRepository, passwordEncoder,
                username, email, bootstrapInput);
    }

    private void givenNoAdminAndASeededProfile() {
        when(userRepository.findAllByProfileType(AdminBootstrapRunner.ADMIN_PROFILE)).thenReturn(List.of());
        when(profileRepository.findByType(AdminBootstrapRunner.ADMIN_PROFILE)).thenReturn(adminProfile());
    }

    private static Profile adminProfile() {
        Profile profile = new Profile();
        profile.setId(1L);
        profile.setType(AdminBootstrapRunner.ADMIN_PROFILE);
        return profile;
    }
}
