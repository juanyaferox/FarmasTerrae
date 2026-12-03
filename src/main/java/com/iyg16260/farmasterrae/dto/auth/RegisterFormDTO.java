package com.iyg16260.farmasterrae.dto.auth;

import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.PasswordUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

@Data
public class RegisterFormDTO {

    @NotBlank(message = "El usuario no puede estar vacío")
    @Size(min = 3, max = 20, message = "El usuario debe tener entre 3 y 20 caracteres")
    @Pattern(regexp = "^\\w{3,20}$", message = "El usuario solo puede contener letras, números y guion bajo")
    private String username;

    @Size(max = 255)
    private String fullName;

    @NotBlank(message = "El correo no puede estar vacío")
    @Email(message = "Debe ser un correo")
    @Size(max = 254)
    private String email;

    @NotBlank
    @Size(min = PasswordUtils.MIN_LENGTH, max = PasswordUtils.MAX_LENGTH)
    @ToString.Exclude
    private String password;

    @NotBlank
    @ToString.Exclude
    private String confirmPassword;

    @Size(max = 255)
    private String phone;

    @AssertTrue(message = AuthMessages.POLICY_VIOLATION)
    public boolean isPasswordPolicyValid() {
        return PasswordUtils.isBlankOrValid(password);
    }

    @AssertTrue(message = AuthMessages.CONFIRMATION_MISMATCH)
    public boolean isConfirmationValid() {
        return PasswordUtils.isConfirmationBlankOrMatching(password, confirmPassword);
    }

    /** Never send submitted secrets back to the browser. */
    public void clearSecretInputs() {
        this.password = null;
        this.confirmPassword = null;
    }
}
