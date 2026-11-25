package com.opspilot.notification;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import com.opspilot.billing.InvoiceIssuedEvent;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.inventory.LowStockEvent;
import com.opspilot.notification.NotificationService.Message;
import com.opspilot.servicerequest.ServiceRequestReviewedEvent;
import com.opspilot.workorder.WorkOrderEvents;

/**
 * Turns business facts into messages. Plain @EventListener = runs synchronously inside the publisher's transaction
 * (same as SessionRevocationListener). The texts contain no internal notes, prices only on the customer's own invoice.
 */
@Component
class NotificationListeners {

    private final NotificationService notifications;
    private final CustomerDirectory customers;

    NotificationListeners(NotificationService notifications, CustomerDirectory customers) {
        this.notifications = notifications;
        this.customers = customers;
    }

    @EventListener
    void on(WorkOrderEvents.TechniciansAssigned e) {
        notifications.toUsers(e.tenantId(), e.technicianIds(), new Message(NotificationType.JOB_ASSIGNED,
                "New job " + e.reference(), "You have been assigned to " + e.reference() + ": " + e.title()
                        + ". Please accept or decline it.", "/technician/jobs/" + e.workOrderId()));
    }

    @EventListener
    void on(WorkOrderEvents.Scheduled e) {
        notifications.toUsers(e.tenantId(), e.technicianIds(), new Message(NotificationType.JOB_SCHEDULED,
                e.reference() + " scheduled", e.reference() + " (" + e.title() + ") is scheduled from "
                        + DateTimeFormatter.ISO_INSTANT.format(e.start()) + " to "
                        + DateTimeFormatter.ISO_INSTANT.format(e.end()) + " (UTC).",
                "/technician/jobs/" + e.workOrderId()));
    }

    @EventListener
    void on(ServiceRequestReviewedEvent e) {
        Message m = e.approved()
                ? new Message(NotificationType.SERVICE_REQUEST_APPROVED, e.reference() + " approved",
                        "Your request " + e.reference() + " (" + e.title() + ") was approved. We will schedule a visit.",
                        "/portal/requests/" + e.serviceRequestId())
                : new Message(NotificationType.SERVICE_REQUEST_REJECTED, e.reference() + " was not accepted",
                        "Your request " + e.reference() + " (" + e.title() + ") was not accepted. Reason: " + e.reason(),
                        "/portal/requests/" + e.serviceRequestId());
        notifications.toUsers(e.tenantId(), customers.loginUserIds(e.tenantId(), e.customerId()), m);
    }

    @EventListener
    void on(WorkOrderEvents.Completed e) {
        notifications.toUsers(e.tenantId(), customers.loginUserIds(e.tenantId(), e.customerId()),
                new Message(NotificationType.JOB_COMPLETED, e.reference() + " completed",
                        "The job " + e.reference() + " (" + e.title() + ") has been completed.",
                        "/portal/work-orders/" + e.workOrderId()));
    }

    @EventListener
    void on(InvoiceIssuedEvent e) {
        notifications.toUsers(e.tenantId(), customers.loginUserIds(e.tenantId(), e.customerId()),
                new Message(NotificationType.INVOICE_ISSUED, "Invoice " + e.number(),
                        "Invoice " + e.number() + " for " + e.currency() + " " + e.total().toPlainString()
                                + " is due on " + e.dueDate() + ".", "/portal/invoices/" + e.invoiceId()));
    }

    @EventListener
    void on(LowStockEvent e) {
        notifications.toOffice(e.tenantId(), new Message(NotificationType.LOW_STOCK, "Low stock: " + e.sku(),
                e.sku() + " " + e.itemName() + " in " + e.warehouseCode() + " is down to " + plain(e.quantity())
                        + " (reorder level " + plain(e.reorderLevel()) + ").", "/inventory/stock?itemId=" + e.itemId()));
    }

    private static String plain(BigDecimal d) {
        return d.stripTrailingZeros().toPlainString();
    }
}
