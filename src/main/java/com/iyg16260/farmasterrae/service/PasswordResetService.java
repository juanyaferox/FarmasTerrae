package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.dto.auth.ForgotPasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.ResetPasswordRequestDTO;
import com.iyg16260.farmasterrae.model.PasswordResetToken;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.PasswordResetTokenRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.IdentifierUtils;
import com.iyg16260.farmasterrae.utils.PasswordUtils;
import com.iyg16260.farmasterrae.utils.ResetTokenUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Optional;

/** Forgot-password flow: single-use, hashed, time-limited reset links delivered by email. */
@Slf4j
@Service
public class PasswordResetService {

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetMailer passwordResetMailer;
    private final SessionRevocationService sessionRevocationService;

    public PasswordResetService(UserRepository userRepository, PasswordResetTokenRepository resetTokenRepository,
                                PasswordEncoder passwordEncoder, PasswordResetMailer passwordResetMailer,
                                SessionRevocationService sessionRevocationService) {
        this.userRepository = userRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordResetMailer = passwordResetMailer;
        this.sessionRevocationService = sessionRevocationService;
    }

    /**
     * Emails a reset link when the address belongs to an account. The response is identical either way,
     * so the form cannot be used to discover registered addresses.
     */
    public ForgotPasswordRequestDTO requestPasswordReset(ForgotPasswordRequestDTO request) {
        String email = IdentifierUtils.normalizeIdentifier(request.getEmail());
        try {
            userRepository.findByEmail(email).ifPresent(this::issueAndSendResetLink);
        } catch (RuntimeException e) {
            // Never log submitted or stored email addresses
            log.warn("Password reset link could not be sent ({})", e.getClass().getSimpleName());
        }
        request.showSuccess(AuthMessages.NEUTRAL_RESET_REQUEST);
        return request;
    }

    @Transactional(readOnly = true)
    public boolean isResetTokenUsable(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            return false;
        }
        Instant now = Instant.now();
        return resetTokenRepository.findByTokenHash(ResetTokenUtils.hashToken(rawToken))
                .filter(resetToken -> resetToken.isUsableAt(now))
                .isPresent();
    }

    @Transactional
    public ResetPasswordRequestDTO resetPassword(ResetPasswordRequestDTO request) {
        Optional<String> violation = PasswordUtils.findViolation(request.getNewPassword(), request.getConfirmPassword());
        if (violation.isPresent()) {
            request.showError(violation.get());
            return request;
        }
        Instant now = Instant.now();
        findResetTarget(request.getToken(), now).ifPresentOrElse(
                target -> completeReset(target, request, now),
                () -> request.showError(AuthMessages.INVALID_OR_EXPIRED_LINK));
        return request;
    }

    private void issueAndSendResetLink(User owner) {
        String rawToken = ResetTokenUtils.generateRawToken();
        PasswordResetToken issued = resetTokenRepository.save(PasswordResetToken.issue(
                owner, ResetTokenUtils.hashToken(rawToken), Instant.now(), ResetTokenUtils.LINK_LIFETIME));
        try {
            passwordResetMailer.sendResetLink(owner, rawToken);
        } catch (RuntimeException e) {
            discardQuietly(issued);
            throw e;
        }
        if (issued.getId() != null) {
            resetTokenRepository.deleteByUserIdAndUsedAtIsNullAndIdNot(owner.getId(), issued.getId());
        }
    }

    /** Best-effort removal of a link that never reached its owner. */
    private void discardQuietly(PasswordResetToken undelivered) {
        if (undelivered.getId() == null) {
            return;
        }
        try {
            resetTokenRepository.deleteById(undelivered.getId());
        } catch (RuntimeException e) {
            log.debug("Undelivered password reset link could not be discarded ({})", e.getClass().getSimpleName());
        }
    }

    private Optional<ResetTarget> findResetTarget(String rawToken, Instant now) {
        if (!StringUtils.hasText(rawToken)) {
            return Optional.empty();
        }
        return resetTokenRepository.findByTokenHashForUpdate(ResetTokenUtils.hashToken(rawToken))
                .filter(resetToken -> resetToken.isUsableAt(now))
                .flatMap(resetToken -> userRepository.findById(resetToken.getUser().getId())
                        .map(owner -> new ResetTarget(resetToken, owner)));
    }

    private void completeReset(ResetTarget target, ResetPasswordRequestDTO request, Instant now) {
        User owner = target.owner();
        owner.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(owner);
        target.resetToken().markUsedAt(now);
        resetTokenRepository.save(target.resetToken());
        resetTokenRepository.deleteByUserIdAndUsedAtIsNull(owner.getId());
        sessionRevocationService.revokeAllSessions(owner);
        request.showSuccess(AuthMessages.RESET_COMPLETED);
    }

    private record ResetTarget(PasswordResetToken resetToken, User owner) {
    }
}
