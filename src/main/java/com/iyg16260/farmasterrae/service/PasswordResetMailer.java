package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

/** Emails password reset links built from the public {@code app.base-url}. */
@Component
public class PasswordResetMailer {

    private static final String SUBJECT = "Restablecer contraseña - FarmasTerrae";
    private static final String RESET_PATH = "/auth/resetPassword?token=";
    private static final String BODY_TEMPLATE = """
            Hola %s,

            Usa este enlace para elegir una contraseña nueva (válido durante %d minutos):
            %s

            Si no has solicitado este cambio, puedes ignorar este mensaje.
            """;

    private final JavaMailSender javaMailSender;
    private final String fromAddress;
    private final String baseUrl;

    public PasswordResetMailer(JavaMailSender javaMailSender,
                               @Value("${spring.mail.username:}") String fromAddress,
                               @Value("${app.base-url}") String baseUrl) {
        Assert.hasText(baseUrl, "app.base-url (APP_BASE_URL) is required");
        this.javaMailSender = javaMailSender;
        this.fromAddress = fromAddress;
        this.baseUrl = stripTrailingSlash(baseUrl.trim());
    }

    /**
     * Sends the reset link to the account's address. Delivery failures propagate as Spring's
     * {@code MailException}; composition failures are wrapped in an {@link IllegalStateException}.
     */
    public void sendResetLink(User recipient, String rawToken) {
        try {
            javaMailSender.send(composeMessage(recipient, rawToken));
        } catch (MessagingException e) {
            throw new IllegalStateException("Password reset email could not be composed", e);
        }
    }

    private MimeMessage composeMessage(User recipient, String rawToken) throws MessagingException {
        MimeMessage message = javaMailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
        if (StringUtils.hasText(fromAddress)) {
            helper.setFrom(fromAddress);
        }
        helper.setTo(recipient.getEmail());
        helper.setSubject(SUBJECT);
        helper.setText(BODY_TEMPLATE.formatted(recipient.getUsername(),
                ResetTokenUtils.LINK_LIFETIME.toMinutes(), baseUrl + RESET_PATH + rawToken));
        return message;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
