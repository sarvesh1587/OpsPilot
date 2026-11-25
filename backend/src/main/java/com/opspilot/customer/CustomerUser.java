package com.opspilot.customer;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Link "this CUSTOMER-role login belongs to this customer". userId is the primary key, so a login can belong to
 * only one customer. Plain UUIDs (D-018): the User entity belongs to the user module.
 * Rows are never updated; there is nothing to audit beyond who created the link and when.
 */
@Getter
@Entity
@Table(name = "customer_users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class CustomerUser {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    CustomerUser(UUID userId, UUID tenantId, UUID customerId, Instant createdAt, UUID createdBy) {
        this.userId = userId;
        this.tenantId = tenantId;
        this.customerId = customerId;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }
}
