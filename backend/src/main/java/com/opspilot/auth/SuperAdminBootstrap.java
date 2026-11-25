package com.opspilot.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;

/**
 * Chicken-and-egg problem: only a SUPER_ADMIN can create organizations, but who creates the first SUPER_ADMIN?
 *
 * On startup, IF both environment variables are set AND no platform user with that email exists, create one.
 * Runs safely on every restart (idempotent). The password lives only in the environment, never in git.
 * After the first login you can unset the variables.
 */
@Slf4j
@Component
class SuperAdminBootstrap implements ApplicationRunner {

    static final int MIN_PASSWORD_LENGTH = 12;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    SuperAdminBootstrap(UserRepository userRepository, PasswordEncoder passwordEncoder,
                        @Value("${opspilot.bootstrap.super-admin.email:}") String email,
                        @Value("${opspilot.bootstrap.super-admin.password:}") String password) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            log.debug("Super admin bootstrap skipped: OPSPILOT_BOOTSTRAP_SUPER_ADMIN_EMAIL/PASSWORD not set");
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "OPSPILOT_BOOTSTRAP_SUPER_ADMIN_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        String normalizedEmail = User.normalizeEmail(email);
        if (userRepository.findByTenantIdIsNullAndEmail(normalizedEmail).isPresent()) {
            log.info("Super admin {} already exists; bootstrap not needed", normalizedEmail);
            return;
        }
        userRepository.save(User.createSuperAdmin(normalizedEmail, passwordEncoder.encode(password), "Platform Admin"));
        log.info("Created initial super admin {}", normalizedEmail); // never log the password
    }
}
