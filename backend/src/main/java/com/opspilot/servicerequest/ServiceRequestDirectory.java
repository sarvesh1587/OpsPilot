package com.opspilot.servicerequest;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ResourceNotFoundException;

/** Public, read-only API of the service request module for other modules. MANDATORY transaction. */
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class ServiceRequestDirectory {

    private final ServiceRequestRepository requests;

    ServiceRequestDirectory(ServiceRequestRepository requests) {
        this.requests = requests;
    }

    /** 404 if not in this organization, 422 if it isn't APPROVED. */
    public ApprovedRequest requireApproved(UUID tenantId, UUID id) {
        ServiceRequest r = requests.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Service request", id));
        if (r.getStatus() != ServiceRequestStatus.APPROVED) {
            throw new BusinessRuleViolationException(
                    "Only APPROVED service requests can become work orders; " + r.reference() + " is " + r.getStatus());
        }
        return new ApprovedRequest(r.getId(), r.reference(), r.getCustomerId(), r.getAssetId(), r.getTitle(),
                r.getDescription(), r.getPriority().name());
    }

    /** id -> "SR-000042" for list screens. */
    public Map<UUID, String> references(UUID tenantId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap(); // not Map.of(): its get(null) throws, and callers look up optional ids
        }
        return requests.findByTenantIdAndIdIn(tenantId, ids).stream()
                .collect(Collectors.toMap(ServiceRequest::getId, ServiceRequest::reference));
    }
}
