package com.iyg16260.farmasterrae.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ChangePasswordRequestDTO extends NewPasswordFormDTO {

    @NotBlank
    private String currentPassword;

    @Override
    public void clearSecretInputs() {
        super.clearSecretInputs();
        this.currentPassword = null;
    }
}
