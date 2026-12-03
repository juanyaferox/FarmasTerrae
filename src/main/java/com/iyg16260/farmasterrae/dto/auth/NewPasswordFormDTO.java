package com.iyg16260.farmasterrae.dto.auth;

import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.PasswordUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** New password plus its confirmation, validated against the shared {@link PasswordUtils} policy. */
@Getter
@Setter
public class NewPasswordFormDTO extends FeedbackFormDTO {

    @NotBlank
    @Size(min = PasswordUtils.MIN_LENGTH, max = PasswordUtils.MAX_LENGTH)
    private String newPassword;

    @NotBlank
    private String confirmPassword;

    @AssertTrue(message = AuthMessages.POLICY_VIOLATION)
    public boolean isPasswordPolicyValid() {
        return PasswordUtils.isBlankOrValid(newPassword);
    }

    @AssertTrue(message = AuthMessages.CONFIRMATION_MISMATCH)
    public boolean isConfirmationValid() {
        return PasswordUtils.isConfirmationBlankOrMatching(newPassword, confirmPassword);
    }

    /** Never send submitted secrets back to the browser. */
    public void clearSecretInputs() {
        this.newPassword = null;
        this.confirmPassword = null;
    }
}
