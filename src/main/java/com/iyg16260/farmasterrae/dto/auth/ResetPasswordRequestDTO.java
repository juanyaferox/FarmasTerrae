package com.iyg16260.farmasterrae.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ResetPasswordRequestDTO extends NewPasswordFormDTO {

    /** Raw value from the emailed link; only its hash is stored server-side. */
    @NotBlank
    private String token;

    public static ResetPasswordRequestDTO forToken(String rawToken) {
        ResetPasswordRequestDTO request = new ResetPasswordRequestDTO();
        request.setToken(rawToken);
        return request;
    }
}
