package com.iyg16260.farmasterrae.utils;

/** User-facing (Spanish) messages shared by the authentication forms, services and validators. */
public final class AuthMessages {

    public static final String POLICY_VIOLATION =
            "La contraseña debe tener entre 12 y 64 caracteres, con mayúsculas, minúsculas y números.";
    public static final String CONFIRMATION_MISMATCH = "No coinciden las contraseñas.";
    public static final String INVALID_OR_EXPIRED_LINK = "El enlace no es válido o ha caducado.";
    public static final String NEUTRAL_RESET_REQUEST =
            "Si el correo está registrado, recibirás un enlace para restablecer tu contraseña.";
    public static final String RESET_COMPLETED = "Contraseña restablecida correctamente. Ya puedes iniciar sesión.";
    public static final String CHANGE_COMPLETED = "Contraseña cambiada correctamente.";
    public static final String CURRENT_INPUT_INCORRECT = "La contraseña actual es incorrecta.";
    public static final String ALL_FIELDS_REQUIRED = "Completa todos los campos.";
    public static final String ACCOUNT_NOT_IDENTIFIED = "No se pudo identificar la cuenta.";
    public static final String USERNAME_TAKEN = "Usuario ya registrado.";
    public static final String EMAIL_TAKEN = "Email ya registrado.";
    public static final String IDENTITY_TAKEN = "Usuario o email ya registrado.";
    public static final String RESET_FORM_INVALID = "Comprueba el enlace y los requisitos de la contraseña.";
    public static final String CHANGE_FORM_INVALID = "Comprueba los campos y los requisitos de la contraseña.";
    public static final String REVIEW_FIELDS = "Revisa los campos indicados.";

    private AuthMessages() {
    }
}
