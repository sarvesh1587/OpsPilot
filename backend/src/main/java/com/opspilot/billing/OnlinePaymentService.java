package com.opspilot.billing;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ErrorCode;
import com.opspilot.common.exception.OpsPilotException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.customer.CustomerContact;
import com.opspilot.customer.CustomerDirectory;

/**
 * Customers pay an invoice online through Razorpay, TEST mode (D-082).
 * 1. {@link #start}: we create a Razorpay order for the balance due and remember it (online_payments).
 * 2. The browser opens Razorpay's checkout. On success it sends the payment id and signature to {@link #confirm}.
 * 3. Razorpay also calls our webhook ({@link #webhook}), in case the customer closed the page before step 2.
 * Steps 2 and 3 both end in {@link #settle}, which records the payment on the invoice once (row lock + status check).
 * The organization and invoice always come from OUR order row, never from what the browser or the webhook says.
 */
@Service
public class OnlinePaymentService {

    private static final Logger log = LoggerFactory.getLogger(OnlinePaymentService.class);
    static final String CURRENCY = "INR"; // Razorpay test mode here: rupees only

    private final JdbcTemplate jdbc;
    private final InvoiceRepository invoices;
    private final InvoicePaymentRepository payments;
    private final CustomerDirectory customers;
    private final CurrentUserProvider currentUser;
    private final RazorpayGateway razorpay;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OnlinePaymentService(JdbcTemplate jdbc, InvoiceRepository invoices, InvoicePaymentRepository payments,
                                CustomerDirectory customers, CurrentUserProvider currentUser, RazorpayGateway razorpay,
                                ApplicationEventPublisher events, ObjectMapper json, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.invoices = invoices;
        this.payments = payments;
        this.customers = customers;
        this.currentUser = currentUser;
        this.razorpay = razorpay;
        this.events = events;
        this.json = json;
        this.tx = tx;
        this.clock = clock;
    }

    public record Checkout(String keyId, String orderId, long amount, String currency, String invoiceReference,
                           String customerName, String email, String phone) {
    }

    public record Result(String status, String invoiceReference) {
    }

    public boolean enabled() {
        return razorpay.enabled();
    }

    /** Creates the Razorpay order for what is still to pay. No database transaction is open during the HTTP call. */
    public Checkout start(UUID invoiceId) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        Mine mine = mine(invoiceId, tenantId, me);
        Invoice invoice = mine.invoice();
        if (!razorpay.enabled()) {
            throw new BusinessRuleViolationException("Online payment is not switched on for this organization");
        }
        if (!invoice.getStatus().acceptsPayments() || invoice.balanceDue().signum() <= 0) {
            throw new BusinessRuleViolationException(invoice.reference() + " has nothing left to pay");
        }
        if (!CURRENCY.equals(invoice.getCurrency())) {
            throw new BusinessRuleViolationException("Online payment works for invoices in INR only");
        }
        BigDecimal amount = invoice.balanceDue();
        RazorpayGateway.Order order = razorpay.createOrder(amount.movePointRight(2).longValueExact(), CURRENCY, invoice.reference(),
                Map.of("invoice", invoice.reference()));
        jdbc.update("""
                INSERT INTO online_payments (id, tenant_id, invoice_id, provider_order_id, amount, currency, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), tenantId, invoiceId, order.id(), amount, CURRENCY, me.userId(), Timestamp.from(clock.instant()));
        CustomerContact contact = mine.contact();
        return new Checkout(razorpay.keyId(), order.id(), order.amountPaise(), CURRENCY, invoice.reference(),
                contact.name(), contact.email(), contact.phone());
    }

    /** The checkout's success handler. Only the customer who owns the invoice; the signature proves Razorpay sent it. */
    public Result confirm(UUID invoiceId, String orderId, String paymentId, String signature) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        mine(invoiceId, tenantId, me);
        Pending p = pending(orderId).filter(x -> x.tenantId().equals(tenantId) && x.invoiceId().equals(invoiceId))
                .orElseThrow(() -> new ResourceNotFoundException("Payment order", orderId));
        if (!razorpay.checkoutSignatureValid(orderId, paymentId, signature)) {
            log.warn("Checkout signature mismatch for order {} (tenant {})", orderId, tenantId);
            throw new SignatureException();
        }
        return settle(p, paymentId);
    }

    /**
     * Razorpay webhook. Signature over the raw body first; unknown events and unknown orders are acknowledged and
     * ignored (Razorpay retries anything that isn't 2xx). Returns what happened, for the log.
     */
    public String webhook(byte[] rawBody, String signature) {
        if (!razorpay.webhookSignatureValid(rawBody, signature)) {
            log.warn("Razorpay webhook with a bad or missing signature refused");
            throw new SignatureException();
        }
        JsonNode root = json.readTree(rawBody);
        String event = root.path("event").asString();
        if (!event.equals("payment.captured") && !event.equals("order.paid")) {
            return "ignored " + event;
        }
        JsonNode payment = root.path("payload").path("payment").path("entity");
        String orderId = payment.path("order_id").asString();
        var p = pending(orderId);
        if (p.isEmpty()) {
            return "unknown order";
        }
        long paise = payment.path("amount").asLong();
        if (paise != p.get().amount().movePointRight(2).longValueExact()) {
            log.warn("Webhook amount {} paise differs from order {} ({}); not recorded", paise, orderId, p.get().amount());
            return "amount mismatch";
        }
        return settle(p.get(), payment.path("id").asString()).status();
    }

    /** Records the money on the invoice exactly once, whichever of checkout and webhook arrives first. */
    Result settle(Pending p, String paymentId) {
        return tx.execute(status -> {
            // lock our order row: checkout and webhook may arrive at the same moment
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT status, provider_payment_id FROM online_payments WHERE id = ? FOR UPDATE", p.id());
            Invoice invoice = invoices.findForUpdate(p.invoiceId(), p.tenantId()).orElseThrow();
            if (!"CREATED".equals(row.get("status"))) {
                return new Result((String) row.get("status"), invoice.reference()); // already done: same answer again
            }
            Instant now = clock.instant();
            boolean fits = invoice.getStatus().acceptsPayments() && p.amount().compareTo(invoice.balanceDue()) <= 0;
            if (fits) {
                invoice.recordPayment(p.amount());
                payments.save(new InvoicePayment(invoice, p.amount(), PaymentMethod.ONLINE, paymentId, today(p.tenantId()),
                        "Paid online (Razorpay test mode)", now, p.createdBy()));
                invoices.saveAndFlush(invoice);
            }
            String result = fits ? "PAID" : "REVIEW";
            jdbc.update("UPDATE online_payments SET status = ?, provider_payment_id = ?, paid_at = ? WHERE id = ?",
                    result, paymentId, Timestamp.from(now), p.id());
            if (!fits) {
                log.warn("Online payment {} for {} no longer fits the invoice (balance changed); marked REVIEW", paymentId, invoice.reference());
            }
            events.publishEvent(new OnlinePaymentReceived(p.tenantId(), invoice.getId(), invoice.reference(), p.amount(), fits));
            return new Result(result, invoice.reference());
        });
    }

    /** Office notification: money arrived online (or arrived but needs a look). */
    public record OnlinePaymentReceived(UUID tenantId, UUID invoiceId, String reference, BigDecimal amount, boolean recorded) {
    }

    record Pending(UUID id, UUID tenantId, UUID invoiceId, BigDecimal amount, UUID createdBy) {
    }

    private java.util.Optional<Pending> pending(String orderId) {
        List<Pending> found = jdbc.query("""
                SELECT id, tenant_id, invoice_id, amount, created_by FROM online_payments
                 WHERE provider = 'RAZORPAY' AND provider_order_id = ?""",
                (rs, i) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                        rs.getBigDecimal(4), rs.getObject(5, UUID.class)), orderId);
        return found.stream().findFirst();
    }

    private LocalDate today(UUID tenantId) {
        String zone = jdbc.queryForObject("SELECT time_zone FROM tenants WHERE id = ?", String.class, tenantId);
        return LocalDate.now(clock.withZone(ZoneId.of(zone)));
    }

    private record Mine(Invoice invoice, CustomerContact contact) {
    }

    /** The signed-in customer's own invoice, read in a short transaction (none stays open during the Razorpay call). */
    private Mine mine(UUID invoiceId, UUID tenantId, CurrentUser me) {
        return tx.execute(status -> {
            UUID customerId = customers.customerIdOfLogin(tenantId, me.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("Customer", me.userId()));
            Invoice invoice = invoices.findForCustomer(invoiceId, tenantId, customerId)
                    .orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId));
            return new Mine(invoice, customers.contact(tenantId, customerId));
        });
    }

    static class SignatureException extends OpsPilotException {
        SignatureException() {
            super(ErrorCode.PAYMENT_SIGNATURE_INVALID, "The payment could not be verified. If money was taken, the office will see it.");
        }
    }
}
