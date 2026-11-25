package com.opspilot.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.common.persistence.JpaAuditingConfig;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.tenant.TenantStatus;

/**
 * Repository slice test on a REAL PostgreSQL (Testcontainers) with the REAL Flyway migrations.
 *
 * - @DataJpaTest starts only JPA + Flyway + repositories (no web, no security).
 * - Each test runs in a transaction that is rolled back at the end, so tests don't affect each other.
 * - saveAndFlush() forces the INSERT to run now, so database constraints fire inside the test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE) // keep PostgreSQL, don't swap to H2
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class IdentityPersistenceTest {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void savingTenantGeneratesUuidV7AndAuditColumns() {
        Tenant tenant = tenantRepository.saveAndFlush(newTenant("coolair"));

        assertThat(tenant.getId()).isNotNull();
        assertThat(tenant.getId().version()).isEqualTo(7);
        assertThat(tenant.getCreatedAt()).isNotNull();
        assertThat(tenant.getUpdatedAt()).isNotNull();
        assertThat(tenant.getVersion()).isZero();
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void tenantCodeAndEmailsAreStoredLowerCase() {
        Tenant tenant = tenantRepository.saveAndFlush(
                Tenant.register("  CoolAir ", "Cool Air", "Asia/Kolkata", "Office@CoolAir.in", null));
        User user = userRepository.saveAndFlush(
                User.createTenantUser(tenant.getId(), "Ravi@CoolAir.IN", "hash", "Ravi", UserRole.MANAGER));

        assertThat(tenantRepository.findByCode("coolair")).contains(tenant);
        assertThat(tenant.getContactEmail()).isEqualTo("office@coolair.in");
        assertThat(user.getEmail()).isEqualTo("ravi@coolair.in");
    }

    @Test
    void invalidTenantCodeIsRejectedByDatabase() {
        assertThatThrownBy(() -> tenantRepository.saveAndFlush(newTenant("cool_air")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_tenants_code_format");
    }

    @Test
    void duplicateTenantCodeIsRejected() {
        tenantRepository.saveAndFlush(newTenant("coolair"));

        assertThatThrownBy(() -> tenantRepository.saveAndFlush(newTenant("coolair")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_tenants_code");
    }

    @Test
    void sameEmailIsAllowedInTwoDifferentTenants() {
        UUID coolAir = tenantRepository.saveAndFlush(newTenant("coolair")).getId();
        UUID liftCo = tenantRepository.saveAndFlush(newTenant("liftco")).getId();

        userRepository.saveAndFlush(User.createTenantUser(coolAir, "amit@gmail.com", "h", "Amit", UserRole.CUSTOMER));
        userRepository.saveAndFlush(User.createTenantUser(liftCo, "amit@gmail.com", "h", "Amit", UserRole.CUSTOMER));

        assertThat(userRepository.findByTenantIdAndEmail(coolAir, "amit@gmail.com")).isPresent();
        assertThat(userRepository.findByTenantIdAndEmail(liftCo, "amit@gmail.com")).isPresent();
    }

    @Test
    void duplicateEmailInSameTenantIsRejected() {
        UUID coolAir = tenantRepository.saveAndFlush(newTenant("coolair")).getId();
        userRepository.saveAndFlush(User.createTenantUser(coolAir, "ravi@coolair.in", "h", "Ravi", UserRole.MANAGER));

        assertThatThrownBy(() -> userRepository.saveAndFlush(
                User.createTenantUser(coolAir, "RAVI@coolair.in", "h", "Ravi 2", UserRole.TECHNICIAN)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_users_tenant_email");
    }

    @Test
    void userOfAnotherTenantIsInvisibleThroughTenantScopedLookup() {
        UUID coolAir = tenantRepository.saveAndFlush(newTenant("coolair")).getId();
        UUID liftCo = tenantRepository.saveAndFlush(newTenant("liftco")).getId();
        User ravi = userRepository.saveAndFlush(
                User.createTenantUser(coolAir, "ravi@coolair.in", "h", "Ravi", UserRole.TECHNICIAN));

        assertThat(userRepository.findByIdAndTenantId(ravi.getId(), coolAir)).contains(ravi);
        assertThat(userRepository.findByIdAndTenantId(ravi.getId(), liftCo)).isEmpty();
        assertThat(userRepository.findByTenantIdAndEmail(liftCo, "ravi@coolair.in")).isEmpty();
    }

    @Test
    void superAdminHasNoTenantAndEmailIsUniqueAmongPlatformUsers() {
        User root = userRepository.saveAndFlush(User.createSuperAdmin("root@opspilot.dev", "h", "Root"));

        assertThat(root.getTenantId()).isNull();
        assertThat(userRepository.findByTenantIdIsNullAndEmail("root@opspilot.dev")).contains(root);
        assertThatThrownBy(() -> userRepository.saveAndFlush(
                User.createSuperAdmin("root@opspilot.dev", "h", "Root 2")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_users_platform_email");
    }

    @Test
    void javaFactoryRefusesSuperAdminInsideTenant() {
        assertThatThrownBy(() -> User.createTenantUser(UUID.randomUUID(), "x@y.com", "h", "X", UserRole.SUPER_ADMIN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Tenant newTenant(String code) {
        return Tenant.register(code, "Tenant " + code, "Asia/Kolkata", null, null);
    }
}
