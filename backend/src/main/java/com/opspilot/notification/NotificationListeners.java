package com.opspilot.notification;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import com.opspilot.billing.InvoiceIssuedEvent;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.inventory.LowStockEvent;
import com.opspilot.notification.NotificationService.Message;
import com.opspilot.quote.QuoteEvents;
import com.opspilot.servicerequest.ServiceRequestReviewedEvent;
import com.opspilot.workorder.WorkOrderEvents;

/**
 * Turns business facts into messages. Plain @EventListener = runs synchronously inside the publisher's transaction
 * (same as SessionRevocationListener). The texts contain no internal notes, prices only on the customer's own invoice.
 */
@Component
class NotificationListeners {

    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private final NotificationService notifications;
    private final CustomerDirectory customers;
    private final JdbcTemplate jdbc;

    NotificationListeners(NotificationService notifications, CustomerDirectory customers, JdbcTemplate jdbc) {
        this.notifications = notifications;
        this.customers = customers;
        this.jdbc = jdbc;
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
                e.reference() + " scheduled", e.reference() + " (" + e.title() + ") is scheduled for "
                        + visit(e) + ".",
                "/technician/jobs/" + e.workOrderId()));
    }

    /** "27 Nov 2026, 10:00-12:00 (Asia/Kolkata)": people read local times, in the organization's zone (D-058). */
    private String visit(WorkOrderEvents.Scheduled e) {
        ZoneId zone = ZoneId.of(jdbc.queryForObject("SELECT time_zone FROM tenants WHERE id = ?", String.class, e.tenantId()));
        var start = e.start().atZone(zone);
        var end = e.end().atZone(zone);
        String until = start.toLocalDate().equals(end.toLocalDate()) ? TIME.format(end) : DAY_TIME.format(end);
        return DAY_TIME.format(start) + "-" + until + " (" + zone.getId() + ")";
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

    @EventListener
    void on(QuoteEvents.Sent e) {
        notifications.toUsers(e.tenantId(), customers.loginUserIds(e.tenantId(), e.customerId()),
                new Message(NotificationType.QUOTE_SENT, "Quote " + e.reference(),
                        "Quote " + e.reference() + " (" + e.title() + ") for " + e.currency() + " "
                                + e.total().toPlainString() + " is waiting for your approval until " + e.validUntil() + ".",
                        "/portal/quotes/" + e.quoteId()));
    }

    @EventListener
    void on(QuoteEvents.Decided e) {
        notifications.toOffice(e.tenantId(), e.approved()
                ? new Message(NotificationType.QUOTE_APPROVED, e.reference() + " approved",
                        e.customerName() + " approved " + e.reference() + " (" + e.title() + "). Create the job from the quote.",
                        "/quotes/" + e.quoteId())
                : new Message(NotificationType.QUOTE_DECLINED, e.reference() + " declined",
                        e.customerName() + " declined " + e.reference() + " (" + e.title() + "). Reason: " + e.reason(),
                        "/quotes/" + e.quoteId()));
    }

    @EventListener
    void on(com.opspilot.billing.OnlinePaymentService.OnlinePaymentReceived e) {
        notifications.toOffice(e.tenantId(), e.recorded()
                ? new Message(NotificationType.ONLINE_PAYMENT_RECEIVED, e.reference() + " paid online",
                        "INR " + plain(e.amount()) + " received online for " + e.reference() + " and recorded on the invoice.",
                        "/invoices/" + e.invoiceId())
                : new Message(NotificationType.ONLINE_PAYMENT_REVIEW, e.reference() + ": online payment to check",
                        "INR " + plain(e.amount()) + " arrived online for " + e.reference() + ", but the invoice no longer had that much "
                                + "to pay (another payment was recorded first). It is NOT on the invoice: check it in Razorpay and refund or adjust.",
                        "/invoices/" + e.invoiceId()));
    }

    private static String plain(BigDecimal d) {
        return d.stripTrailingZeros().toPlainString();
    }
}
