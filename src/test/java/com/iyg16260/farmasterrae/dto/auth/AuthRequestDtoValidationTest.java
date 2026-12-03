package com.iyg16260.farmasterrae.dto.auth;

import com.iyg16260.farmasterrae.support.TestCredentials;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;

class AuthRequestDtoValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    static Stream<Arguments> validRequests() {
        return Stream.of(
                Arguments.of(named("registration", validRegistration())),
                Arguments.of(named("password change", validChange())),
                Arguments.of(named("password reset", validReset())),
                Arguments.of(named("forgot password", forgot("member@example.com"))));
    }

    @ParameterizedTest
    @MethodSource("validRequests")
    void validRequestsHaveNoViolations(Object request) {
        assertThat(VALIDATOR.validate(request)).isEmpty();
    }

    static Stream<Arguments> invalidRequests() {
        String weak = TestCredentials.withoutDigit();
        String other = TestCredentials.validCredential();
        return Stream.of(
                invalid("weak registration", registration(r -> setBoth(r, weak)), "passwordPolicyValid"),
                invalid("mismatched registration", registration(r -> r.setConfirmPassword(other)), "confirmationValid"),
                invalid("short registration", registration(r -> setBoth(r, TestCredentials.tooShort())), "password"),
                invalid("blank registration confirmation", registration(r -> r.setConfirmPassword(" ")), "confirmPassword"),
                invalid("registration without email", registration(r -> r.setEmail(null)), "email"),
                invalid("weak change", change(r -> setBoth(r, weak)), "passwordPolicyValid"),
                invalid("mismatched change", change(r -> r.setConfirmPassword(other)), "confirmationValid"),
                invalid("change without current value", change(r -> r.setCurrentPassword("")), "currentPassword"),
                invalid("long change", change(r -> setBoth(r, TestCredentials.tooLong())), "newPassword"),
                invalid("reset without link", reset(r -> r.setToken(null)), "token"),
                invalid("weak reset", reset(r -> setBoth(r, weak)), "passwordPolicyValid"),
                invalid("mismatched reset", reset(r -> r.setConfirmPassword(other)), "confirmationValid"),
                invalid("forgot with malformed email", forgot("not-an-email"), "email"),
                invalid("forgot with blank email", forgot(" "), "email"),
                invalid("forgot with oversized email", forgot("a".repeat(250) + "@example.com"), "email"));
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void invalidRequestsReportTheBrokenProperty(Object request, String expectedProperty) {
        assertThat(VALIDATOR.validate(request))
                .extracting(violation -> violation.getPropertyPath().toString())
                .contains(expectedProperty);
    }

    @Test
    void blankConfirmationIsOnlyReportedByNotBlank() {
        RegisterFormDTO request = registration(r -> r.setConfirmPassword(null));

        assertThat(VALIDATOR.validate(request))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("confirmPassword");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "bad name", "user-name", "averyveryverylongusername"})
    void registrationRejectsMalformedUsernames(String username) {
        RegisterFormDTO request = registration(r -> r.setUsername(username));

        assertThat(VALIDATOR.validate(request))
                .extracting(ConstraintViolation::getPropertyPath)
                .extracting(Object::toString)
                .contains("username");
    }

    @Test
    void clearingSecretsKeepsTheOtherFields() {
        RegisterFormDTO registration = validRegistration();
        ChangePasswordRequestDTO change = validChange();
        ResetPasswordRequestDTO reset = validReset();

        registration.clearSecretInputs();
        change.clearSecretInputs();
        reset.clearSecretInputs();

        assertThat(registration).extracting(RegisterFormDTO::getPassword, RegisterFormDTO::getConfirmPassword)
                .containsOnlyNulls();
        assertThat(registration.getUsername()).isEqualTo("new_user");
        assertThat(change).extracting(ChangePasswordRequestDTO::getCurrentPassword,
                ChangePasswordRequestDTO::getNewPassword, ChangePasswordRequestDTO::getConfirmPassword).containsOnlyNulls();
        assertThat(reset).extracting(ResetPasswordRequestDTO::getNewPassword, ResetPasswordRequestDTO::getConfirmPassword)
                .containsOnlyNulls();
        assertThat(reset.getToken()).isNotNull();
    }

    @Test
    void registrationToStringNeverPrintsSecrets() {
        RegisterFormDTO registration = validRegistration();

        assertThat(registration.toString()).contains("new_user").doesNotContain(registration.getPassword());
    }

    @Test
    void feedbackCarriesTheMessageAndItsType() {
        FeedbackFormDTO feedback = new FeedbackFormDTO();

        feedback.showError("error text");
        assertThat(feedback).extracting(FeedbackFormDTO::getMessageType, FeedbackFormDTO::getMessage)
                .containsExactly(FeedbackFormDTO.ERROR_TYPE, "error text");

        feedback.showSuccess("success text");
        assertThat(feedback).extracting(FeedbackFormDTO::getMessageType, FeedbackFormDTO::getMessage)
                .containsExactly(FeedbackFormDTO.SUCCESS_TYPE, "success text");
    }

    private static Arguments invalid(String description, Object request, String expectedProperty) {
        return Arguments.of(named(description, request), expectedProperty);
    }

    private static void setBoth(RegisterFormDTO request, String value) {
        request.setPassword(value);
        request.setConfirmPassword(value);
    }

    private static void setBoth(NewPasswordFormDTO request, String value) {
        request.setNewPassword(value);
        request.setConfirmPassword(value);
    }

    private static RegisterFormDTO validRegistration() {
        String credential = TestCredentials.validCredential();
        RegisterFormDTO request = new RegisterFormDTO();
        request.setUsername("new_user");
        request.setEmail("new_user@example.com");
        request.setPassword(credential);
        request.setConfirmPassword(credential);
        return request;
    }

    private static RegisterFormDTO registration(Consumer<RegisterFormDTO> change) {
        RegisterFormDTO request = validRegistration();
        change.accept(request);
        return request;
    }

    private static ChangePasswordRequestDTO validChange() {
        ChangePasswordRequestDTO request = new ChangePasswordRequestDTO();
        request.setCurrentPassword(TestCredentials.validCredential());
        setBoth(request, TestCredentials.validCredential());
        return request;
    }

    private static ChangePasswordRequestDTO change(Consumer<ChangePasswordRequestDTO> change) {
        ChangePasswordRequestDTO request = validChange();
        change.accept(request);
        return request;
    }

    private static ResetPasswordRequestDTO validReset() {
        ResetPasswordRequestDTO request = ResetPasswordRequestDTO.forToken(ResetTokenUtils.generateRawToken());
        setBoth(request, TestCredentials.validCredential());
        return request;
    }

    private static ResetPasswordRequestDTO reset(Consumer<ResetPasswordRequestDTO> change) {
        ResetPasswordRequestDTO request = validReset();
        change.accept(request);
        return request;
    }

    private static ForgotPasswordRequestDTO forgot(String email) {
        ForgotPasswordRequestDTO request = new ForgotPasswordRequestDTO();
        request.setEmail(email);
        return request;
    }
}
