package com.iyg16260.farmasterrae.utils;

import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordUtilsTest {

    static Stream<String> acceptedCandidates() {
        return Stream.of(
                TestCredentials.ofLength(PasswordUtils.MIN_LENGTH),
                TestCredentials.ofLength(PasswordUtils.MAX_LENGTH),
                TestCredentials.validCredential(),
                TestCredentials.withUnicodeLetters(),
                TestCredentials.withSpacesAndSymbols());
    }

    static Stream<String> rejectedCandidates() {
        return Stream.of(
                TestCredentials.ofLength(PasswordUtils.MIN_LENGTH - 1),
                TestCredentials.ofLength(PasswordUtils.MAX_LENGTH + 1),
                TestCredentials.exceedingUtf8Limit(),
                TestCredentials.withControlCharacter(),
                TestCredentials.withoutUppercase(),
                TestCredentials.withoutLowercase(),
                TestCredentials.withoutDigit());
    }

    @ParameterizedTest
    @MethodSource("acceptedCandidates")
    void acceptsCandidatesThatFollowThePolicy(String candidate) {
        assertThat(PasswordUtils.isValidPassword(candidate)).isTrue();
        assertThat(PasswordUtils.isBlankOrValid(candidate)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("rejectedCandidates")
    void rejectsCandidatesThatBreakThePolicy(String candidate) {
        assertThat(PasswordUtils.isValidPassword(candidate)).isFalse();
    }

    @ParameterizedTest
    @MethodSource("rejectedCandidates")
    void blankOrValidRejectsPresentButWeakCandidates(String candidate) {
        assertThat(PasswordUtils.isBlankOrValid(candidate)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void blankCandidatesAreLeftToNotBlank(String blank) {
        assertThat(PasswordUtils.isBlankOrValid(blank)).isTrue();
        assertThat(PasswordUtils.isConfirmationBlankOrMatching(TestCredentials.validCredential(), blank)).isTrue();
    }

    static Stream<Arguments> confirmationPairs() {
        String candidate = TestCredentials.validCredential();
        return Stream.of(
                Arguments.of(candidate, candidate, true),
                Arguments.of(candidate, TestCredentials.validCredential(), false),
                Arguments.of(candidate, null, false),
                Arguments.of(null, candidate, false));
    }

    @ParameterizedTest
    @MethodSource("confirmationPairs")
    void matchesConfirmationOnlyForEqualNonNullValues(String candidate, String confirmation, boolean expected) {
        assertThat(PasswordUtils.matchesConfirmation(candidate, confirmation)).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("confirmationPairs")
    void presentConfirmationMustMatch(String candidate, String confirmation, boolean expected) {
        boolean blankConfirmation = confirmation == null;
        assertThat(PasswordUtils.isConfirmationBlankOrMatching(candidate, confirmation))
                .isEqualTo(expected || blankConfirmation);
    }

    static Stream<Arguments> violations() {
        String candidate = TestCredentials.validCredential();
        String weak = TestCredentials.withoutDigit();
        return Stream.of(
                Arguments.of(weak, weak, AuthMessages.POLICY_VIOLATION),
                Arguments.of(null, null, AuthMessages.POLICY_VIOLATION),
                Arguments.of(candidate, TestCredentials.validCredential(), AuthMessages.CONFIRMATION_MISMATCH),
                Arguments.of(candidate, candidate, null));
    }

    /** A {@code null} expected message means the pair breaks no rule. */
    @ParameterizedTest
    @MethodSource("violations")
    void findViolationReportsTheFirstBrokenRule(String candidate, String confirmation, String expectedMessage) {
        assertThat(PasswordUtils.findViolation(candidate, confirmation)).isEqualTo(Optional.ofNullable(expectedMessage));
    }
}
