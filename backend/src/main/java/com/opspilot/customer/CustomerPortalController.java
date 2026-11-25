package com.opspilot.customer;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.customer.dto.PortalCustomerResponse;

/**
 * What a CUSTOMER login can see. There is no customer id in the URL: the server works it out from the token,
 * so a customer can't ask for somebody else's account by changing a number. Service requests and invoices join
 * this portal in later milestones.
 */
@RestController
@RequestMapping("/api/v1/portal")
@PreAuthorize("hasRole('CUSTOMER')")
public class CustomerPortalController {

    private final CustomerService customerService;

    public CustomerPortalController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping("/customer")
    public PortalCustomerResponse myCustomer() {
        return customerService.myCustomer();
    }
}
