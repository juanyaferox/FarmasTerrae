package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.IOException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PasswordResetMailerTest {

    private static final String FROM_ADDRESS = "noreply@farmasterrae.local";
    private static final String BASE_URL = "https://shop.example";
    private static final Session SESSION = Session.getInstance(new Properties());

    private final JavaMailSender javaMailSender = mock(JavaMailSender.class);
    private final String rawToken = ResetTokenUtils.generateRawToken();

    @Test
    void sendsTheLinkToTheAccountAddressFromTheConfiguredSender() throws MessagingException, IOException {
        MimeMessage message = givenNewMessage();

        new PasswordResetMailer(javaMailSender, FROM_ADDRESS, BASE_URL).sendResetLink(recipient(), rawToken);

        verify(javaMailSender).send(message);
        assertThat(message.getRecipients(Message.RecipientType.TO)).extracting(Object::toString)
                .containsExactly("member@example.com");
        assertThat(message.getFrom()).extracting(Object::toString).containsExactly(FROM_ADDRESS);
        assertThat(message.getSubject()).isEqualTo("Restablecer contraseña - FarmasTerrae");
        assertThat(message.getContent()).asString()
                .contains("Hola member,", "30 minutos", BASE_URL + "/auth/resetPassword?token=" + rawToken);
    }

    @Test
    void blankSenderLeavesTheFromHeaderToTheMailServer() throws MessagingException {
        MimeMessage message = givenNewMessage();

        new PasswordResetMailer(javaMailSender, "", BASE_URL).sendResetLink(recipient(), rawToken);

        assertThat(message.getHeader("From")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {BASE_URL, BASE_URL + "/"})
    void buildsTheSameLinkWithOrWithoutATrailingSlash(String baseUrl) throws MessagingException, IOException {
        MimeMessage message = givenNewMessage();

        new PasswordResetMailer(javaMailSender, FROM_ADDRESS, baseUrl).sendResetLink(recipient(), rawToken);

        assertThat(message.getContent()).asString()
                .contains(BASE_URL + "/auth/resetPassword?token=" + rawToken)
                .doesNotContain(BASE_URL + "//auth");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void rejectsBlankBaseUrlAtStartup(String blankBaseUrl) {
        assertThatThrownBy(() -> new PasswordResetMailer(javaMailSender, FROM_ADDRESS, blankBaseUrl))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.base-url");
    }

    @Test
    void compositionFailuresAreWrappedAndNothingIsSent() {
        when(javaMailSender.createMimeMessage()).thenReturn(new UnwritableSubjectMessage());
        PasswordResetMailer mailer = new PasswordResetMailer(javaMailSender, FROM_ADDRESS, BASE_URL);
        User recipient = recipient();

        assertThatThrownBy(() -> mailer.sendResetLink(recipient, rawToken))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(MessagingException.class);
        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    private MimeMessage givenNewMessage() {
        MimeMessage message = new MimeMessage(SESSION);
        when(javaMailSender.createMimeMessage()).thenReturn(message);
        return message;
    }

    private static User recipient() {
        User user = new User();
        user.setUsername("member");
        user.setEmail("member@example.com");
        return user;
    }

    /** Simulates a message that cannot be composed. */
    private static final class UnwritableSubjectMessage extends MimeMessage {

        UnwritableSubjectMessage() {
            super(SESSION);
        }

        @Override
        public void setSubject(String subject, String charset) throws MessagingException {
            throw new MessagingException("subject rejected");
        }
    }
}
