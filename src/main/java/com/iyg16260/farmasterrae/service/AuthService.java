package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.dto.auth.ChangePasswordRequestDTO;
import com.iyg16260.farmasterrae.dto.auth.RegisterFormDTO;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.PasswordResetTokenRepository;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.utils.AuthMessages;
import com.iyg16260.farmasterrae.utils.PasswordUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static com.iyg16260.farmasterrae.utils.IdentifierUtils.normalizeIdentifier;

/** Account registration and authenticated password changes. */
@Service
public class AuthService {

    private static final String DEFAULT_PROFILE = "USER";

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionRevocationService sessionRevocationService;

    public AuthService(UserRepository userRepository, ProfileRepository profileRepository,
                       PasswordResetTokenRepository resetTokenRepository, PasswordEncoder passwordEncoder,
                       SessionRevocationService sessionRevocationService) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionRevocationService = sessionRevocationService;
    }

    /**
     * Registra el usuario a partir del formulario (username y email normalizados, contraseña cifrada)
     *
     * @throws ResponseStatusException BAD_REQUEST si la contraseña no cumple la política,
     *                                 CONFLICT si el usuario o el email ya existen
     */
    @Transactional
    public void registerUser(RegisterFormDTO form) {
        Optional<String> violation = PasswordUtils.findViolation(form.getPassword(), form.getConfirmPassword());
        if (violation.isPresent()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, violation.get());
        }
        String username = normalizeIdentifier(form.getUsername());
        String email = normalizeIdentifier(form.getEmail());
        ensureIdentityAvailable(username, email);
        saveNewUser(buildUser(form, username, email));
    }

    /**
     * Cambia la contraseña tras verificar la actual contra la cuenta recargada de la BBDD, invalida los
     * enlaces de recuperación pendientes y cierra el resto de sesiones
     *
     * @return el mismo DTO con el mensaje de éxito o error
     */
    @Transactional
    public ChangePasswordRequestDTO changePassword(ChangePasswordRequestDTO request, User principal,
                                                   String currentSessionId) {
        validateChangeRequest(request, principal).ifPresentOrElse(
                request::showError,
                () -> applyChange(request, principal.getId(), currentSessionId));
        return request;
    }

    private void ensureIdentityAvailable(String username, String email) {
        if (userRepository.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, AuthMessages.USERNAME_TAKEN);
        }
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, AuthMessages.EMAIL_TAKEN);
        }
    }

    private User buildUser(RegisterFormDTO form, String username, String email) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(form.getFullName());
        user.setPhone(form.getPhone());
        user.setPassword(passwordEncoder.encode(form.getPassword()));
        user.setProfile(profileRepository.findByType(DEFAULT_PROFILE));
        return user;
    }

    /** The unique constraints still win a race between the availability check and the insert. */
    private void saveNewUser(User user) {
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, AuthMessages.IDENTITY_TAKEN, e);
        }
    }

    private static Optional<String> validateChangeRequest(ChangePasswordRequestDTO request, User principal) {
        if (principal == null || principal.getId() == null) {
            return Optional.of(AuthMessages.ACCOUNT_NOT_IDENTIFIED);
        }
        if (hasMissingInput(request)) {
            return Optional.of(AuthMessages.ALL_FIELDS_REQUIRED);
        }
        return PasswordUtils.findViolation(request.getNewPassword(), request.getConfirmPassword());
    }

    private static boolean hasMissingInput(ChangePasswordRequestDTO request) {
        return request.getCurrentPassword() == null
                || request.getNewPassword() == null
                || request.getConfirmPassword() == null;
    }

    private void applyChange(ChangePasswordRequestDTO request, Long accountId, String currentSessionId) {
        userRepository.findById(accountId).ifPresentOrElse(
                account -> changeIfCurrentMatches(account, request, currentSessionId),
                () -> request.showError(AuthMessages.ACCOUNT_NOT_IDENTIFIED));
    }

    private void changeIfCurrentMatches(User account, ChangePasswordRequestDTO request, String currentSessionId) {
        if (!currentInputMatches(account, request.getCurrentPassword())) {
            request.showError(AuthMessages.CURRENT_INPUT_INCORRECT);
            return;
        }
        account.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(account);
        resetTokenRepository.deleteByUserIdAndUsedAtIsNull(account.getId());
        sessionRevocationService.revokeOtherSessions(account, currentSessionId);
        request.showSuccess(AuthMessages.CHANGE_COMPLETED);
    }

    private boolean currentInputMatches(User account, String currentInput) {
        String storedHash = account.getPassword();
        return storedHash != null && passwordEncoder.matches(currentInput, storedHash);
    }
}
