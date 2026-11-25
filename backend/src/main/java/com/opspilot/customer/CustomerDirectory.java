package com.opspilot.customer;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ResourceNotFoundException;

/**
 * Public, read-only API of the customer module for OTHER modules. They get CustomerRef records, never the
 * Customer entity or the repositories. Every method takes the caller's tenantId (from the JWT).
 * MANDATORY: always part of the calling module's transaction.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class CustomerDirectory {

    private final CustomerRepository customers;
    private final CustomerUserRepository links;

    CustomerDirectory(CustomerRepository customers, CustomerUserRepository links) {
        this.customers = customers;
        this.links = links;
    }

    /** User ids of the customer's portal logins (any status; the notification module keeps only ACTIVE ones). */
    public java.util.List<UUID> loginUserIds(UUID tenantId, UUID customerId) {
        return links.findByTenantIdAndCustomerId(tenantId, customerId).stream().map(CustomerUser::getUserId).toList();
    }

    /** 404 when the customer doesn't exist in this organization (another organization's id looks the same). */
    public CustomerRef require(UUID tenantId, UUID customerId) {
        return customers.findByIdAndTenantId(customerId, tenantId)
                .map(CustomerRef::from)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", customerId));
    }

    /** For list screens: id -> customer, one query for the whole page. */
    public Map<UUID, CustomerRef> findAll(UUID tenantId, Collection<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return Collections.emptyMap(); // not Map.of(): its get(null) throws, and callers look up optional ids
        }
        return customers.findByTenantIdAndIdIn(tenantId, customerIds).stream()
                .map(CustomerRef::from)
                .collect(Collectors.toMap(CustomerRef::id, Function.identity()));
    }

    /** Name, phone and address: what a technician needs to reach the site. */
    public CustomerContact contact(UUID tenantId, UUID customerId) {
        return customers.findByIdAndTenantId(customerId, tenantId)
                .map(CustomerContact::from)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", customerId));
    }

    /** Which customer a CUSTOMER-role login belongs to (empty for employees). */
    public Optional<UUID> customerIdOfLogin(UUID tenantId, UUID userId) {
        return links.findByUserIdAndTenantId(userId, tenantId).map(CustomerUser::getCustomerId);
    }
}
