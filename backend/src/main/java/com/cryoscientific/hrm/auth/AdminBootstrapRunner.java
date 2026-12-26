package com.cryoscientific.hrm.auth;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;

/**
 * Controlled one-time setup for the very first HR_ADMIN account.
 * Runs automatically on startup ONLY when BOOTSTRAP_ADMIN_ENABLED=true AND no HR_ADMIN exists yet.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.bootstrap.admin-enabled:false}")
    private boolean enabled;

    @Value("${app.bootstrap.admin-username:}")
    private String username;

    @Value("${app.bootstrap.admin-email:}")
    private String email;

    @Value("${app.bootstrap.admin-password:}")
    private String password;

    @Value("${app.bootstrap.manager-enabled:true}")
    private boolean managerEnabled;

    @Value("${app.bootstrap.manager-username:manager}")
    private String managerUsername;

    @Value("${app.bootstrap.manager-email:manager@cryoscientific.com}")
    private String managerEmail;

    @Value("${app.bootstrap.manager-password:Manager@Cryo}")
    private String managerPassword;

    @Override
    public void run(ApplicationArguments args) {
        bootstrapAdmin();
        bootstrapManager();
    }

    private void bootstrapAdmin() {
        if (!enabled) {
            return;
        }
        if (userRepository.countByRole(Role.HR_ADMIN) > 0) {
            log.info("Bootstrap skipped: HR_ADMIN already exists.");
            return;
        }
        if (username.isBlank() || email.isBlank() || password.isBlank()) {
            throw new IllegalStateException(
                    "Set BOOTSTRAP_ADMIN_USERNAME, BOOTSTRAP_ADMIN_EMAIL, and BOOTSTRAP_ADMIN_PASSWORD.");
        }

        User admin = User.builder()
                .username(username.trim().toLowerCase(Locale.ROOT))
                .email(email.trim().toLowerCase(Locale.ROOT))
                .passwordHash(passwordEncoder.encode(password))
                .role(Role.HR_ADMIN)
                .active(true)
                .createdAt(Instant.now())
                .build();

        userRepository.save(admin);
        log.info("Created initial HR_ADMIN account for '{}'. Remember to set BOOTSTRAP_ADMIN_ENABLED=false!", admin.getEmail());
    }

    private void bootstrapManager() {
        if (!managerEnabled) {
            return;
        }
        String cleanUsername = managerUsername.trim().toLowerCase(Locale.ROOT);
        String cleanEmail = managerEmail.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsername(cleanUsername) || userRepository.existsByEmail(cleanEmail)) {
            return;
        }

        User manager = User.builder()
                .username(cleanUsername)
                .email(cleanEmail)
                .passwordHash(passwordEncoder.encode(managerPassword))
                .role(Role.MANAGER)
                .active(true)
                .mustChangePassword(false)
                .createdAt(Instant.now())
                .build();

        userRepository.save(manager);
        log.info("Created separate MANAGER account '{}' ({}).", manager.getUsername(), manager.getEmail());
    }
}
