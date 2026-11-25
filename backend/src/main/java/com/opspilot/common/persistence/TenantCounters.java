package com.opspilot.common.persistence;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Human-friendly running numbers per organization: SR-000001, SR-000002, ... (D-030).
 *
 * One atomic statement: the first call inserts 1; later calls add 1 to the existing row and return it. The row stays
 * locked until the caller's transaction ends, so two parallel requests get different numbers, and if the caller rolls
 * back, the increment rolls back too (no gaps). MANDATORY because the number must be saved in the SAME transaction as
 * the row that uses it.
 */
@Component
public class TenantCounters {

    private static final String NEXT = """
            INSERT INTO tenant_counters (tenant_id, name, last_value) VALUES (?, ?, 1)
            ON CONFLICT (tenant_id, name) DO UPDATE SET last_value = tenant_counters.last_value + 1
            RETURNING last_value
            """;

    private final JdbcTemplate jdbc;

    public TenantCounters(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long next(UUID tenantId, String counterName) {
        Long value = jdbc.queryForObject(NEXT, Long.class, tenantId, counterName);
        if (value == null) {
            throw new IllegalStateException("Counter " + counterName + " returned no value");
        }
        return value;
    }
}
