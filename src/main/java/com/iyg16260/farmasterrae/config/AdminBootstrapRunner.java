package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.utils.PasswordUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Creates the first {@code ADMIN} account from {@code ADMIN_BOOTSTRAP_USERNAME},
 * {@code ADMIN_BOOTSTRAP_EMAIL} and {@code ADMIN_BOOTSTRAP_PASSWORD}.
 * <p>
 * Production only seeds the ADMIN/USER profiles, so this is how a fresh deployment gets its
 * administrator. Nothing happens unless all three values are set, and nothing happens once any
 * {@code ADMIN} user exists. The configured values are never logged.
 */
@Slf4j
@Component
@Order(AdminBootstrapRunner.RUNNER_ORDER)
public class AdminBootstrapRunner implements ApplicationRunner {

    /** Runs right after {@link LiquibaseRunnerConfig}, which seeds the ADMIN profile in prod. */
    public static final int RUNNER_ORDER = LiquibaseRunnerConfig.RUNNER_ORDER + 1;

    static final String ADMIN_PROFILE = "ADMIN";

    static final String INCOMPLETE_SETTINGS_REASON = "ADMIN_BOOTSTRAP_USERNAME, ADMIN_BOOTSTRAP_EMAIL and "
            + "ADMIN_BOOTSTRAP_PASSWORD must all be set.";
    static final String INVALID_USERNAME_REASON =
            "ADMIN_BOOTSTRAP_USERNAME must have 3-20 letters, digits or underscores.";
    static final String INVALID_EMAIL_REASON = "ADMIN_BOOTSTRAP_EMAIL is not a valid email address.";
    static final String POLICY_VIOLATION_REASON =
            "ADMIN_BOOTSTRAP_PASSWORD does not meet the configured complexity rules.";
    static final String MISSING_ADMIN_PROFILE_REASON =
            "the ADMIN profile does not exist yet (has the profiles seed run?).";
    static final String IDENTITY_TAKEN_REASON =
            "the configured username or email already belongs to another account.";
    static final String STORAGE_CONFLICT_REASON =
            "the account could not be stored because it conflicts with an existing user.";

    private static final String SKIP_LOG_TEMPLATE = "Admin bootstrap skipped: {}";
    private static final String ADMIN_EXISTS_MESSAGE = "Admin bootstrap skipped: an ADMIN account already exists; "
            + "the ADMIN_BOOTSTRAP_* settings can be removed.";
    private static final String ADMIN_CREATED_MESSAGE = "Admin bootstrap: created the initial ADMIN account; "
            + "remove ADMIN_BOOTSTRAP_PASSWORD from the environment.";

    /** Same rule that {@code User} enforces before persisting a username. */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9_]{3,20}$");
    /** Basic sanity check only (registration relies on {@code @Email}). */
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+$");

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String email;
    private final String password;

    public AdminBootstrapRunner(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin-bootstrap.username:}") String username,
            @Value("${app.admin-bootstrap.email:}") String email,
            @Value("${app.admin-bootstrap.password:}") String password) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.passwordEncoder = passwordEncoder;
        this.username = normalize(username);
        this.email = normalize(email);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        bootstrapAdmin();
    }

    /**
     * @return {@code true} if the initial ADMIN account was created
     */
    boolean bootstrapAdmin() {
        if (!isAnySettingPresent()) {
            return false;
        }
        if (!areAllSettingsPresent()) {
            return skip(INCOMPLETE_SETTINGS_REASON);
        }
        if (hasExistingAdministrator()) {
            log.info(ADMIN_EXISTS_MESSAGE);
            return false;
        }
        return findInvalidSetting()
                .map(this::skip)
                .orElseGet(this::createAdminWhenPossible);
    }

    private boolean createAdminWhenPossible() {
        Profile adminProfile = profileRepository.findByType(ADMIN_PROFILE);
        if (adminProfile == null) {
            return skip(MISSING_ADMIN_PROFILE_REASON);
        }
        if (isIdentityTaken()) {
            return skip(IDENTITY_TAKEN_REASON);
        }
        return persistInitialAdmin(adminProfile);
    }

    private boolean isAnySettingPresent() {
        return StringUtils.hasText(username) || StringUtils.hasText(email) || StringUtils.hasText(password);
    }

    private boolean areAllSettingsPresent() {
        return StringUtils.hasText(username) && StringUtils.hasText(email) && StringUtils.hasText(password);
    }

    private boolean hasExistingAdministrator() {
        return !userRepository.findAllByProfileType(ADMIN_PROFILE).isEmpty();
    }

    private Optional<String> findInvalidSetting() {
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            return Optional.of(INVALID_USERNAME_REASON);
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            return Optional.of(INVALID_EMAIL_REASON);
        }
        if (!PasswordUtils.isValidPassword(password)) {
            return Optional.of(POLICY_VIOLATION_REASON);
        }
        return Optional.empty();
    }

    private boolean isIdentityTaken() {
        return userRepository.existsByUsername(username) || userRepository.existsByEmail(email);
    }

    private boolean persistInitialAdmin(Profile adminProfile) {
        User admin = buildAdminUser(adminProfile);
        try {
            userRepository.save(admin);
        } catch (DataIntegrityViolationException e) {
            return skip(STORAGE_CONFLICT_REASON);
        }
        log.info(ADMIN_CREATED_MESSAGE);
        return true;
    }

    private User buildAdminUser(Profile adminProfile) {
        User admin = new User();
        admin.setUsername(username);
        admin.setEmail(email);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setProfile(adminProfile);
        return admin;
    }

    private boolean skip(String reason) {
        log.warn(SKIP_LOG_TEMPLATE, reason);
        return false;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
