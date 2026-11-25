package com.opspilot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * Pure unit test: no Spring, no database. Mockito replaces the repository and encoder with fakes
 * so we can test ONLY the bootstrap's decisions, in milliseconds.
 */
@ExtendWith(MockitoExtension.class)
class SuperAdminBootstrapTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;

    @Test
    void doesNothingWhenVariablesAreNotSet() {
        new SuperAdminBootstrap(userRepository, passwordEncoder, "", "").run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void createsSuperAdminWithHashedPasswordAndLowerCaseEmail() {
        when(userRepository.findByTenantIdIsNullAndEmail("root@opspilot.dev")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("a-long-enough-password")).thenReturn("$2a$12$hash");

        new SuperAdminBootstrap(userRepository, passwordEncoder, "Root@OpsPilot.dev", "a-long-enough-password")
                .run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("root@opspilot.dev");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("$2a$12$hash");
        assertThat(saved.getValue().getRole()).isEqualTo(UserRole.SUPER_ADMIN);
        assertThat(saved.getValue().getTenantId()).isNull();
    }

    @Test
    void isIdempotentWhenSuperAdminAlreadyExists() {
        when(userRepository.findByTenantIdIsNullAndEmail("root@opspilot.dev"))
                .thenReturn(Optional.of(User.createSuperAdmin("root@opspilot.dev", "x", "Root")));

        new SuperAdminBootstrap(userRepository, passwordEncoder, "root@opspilot.dev", "a-long-enough-password")
                .run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void refusesShortPasswords() {
        SuperAdminBootstrap bootstrap =
                new SuperAdminBootstrap(userRepository, passwordEncoder, "root@opspilot.dev", "short");

        assertThatThrownBy(() -> bootstrap.run(null)).isInstanceOf(IllegalStateException.class);
    }
}
