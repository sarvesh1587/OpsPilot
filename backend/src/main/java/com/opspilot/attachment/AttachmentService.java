package com.opspilot.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.user.UserRole;

/**
 * Photos, files and signatures on a work order (D-078). Who may do what is decided here, in one place:
 * - office (ADMIN, MANAGER): everything on any job of the organization;
 * - technician: only on a job they are on (PENDING or ACCEPTED): see everything, add photos, delete their own photos
 *   while the job is open, take the customer's signature once the work has started;
 * - customer login: only their own company's jobs, and only photos and the signature (office files are internal).
 * Anything else is 404, the same as a job that does not exist, so ids from other organizations reveal nothing.
 */
@Service
public class AttachmentService {

    static final long MAX_BYTES = 10L * 1024 * 1024;
    static final int MAX_PER_JOB = 30;

    private final JdbcTemplate jdbc;
    private final FileStorage storage;
    private final CurrentUserProvider currentUser;
    private final CustomerDirectory customers;
    private final Clock clock;

    public AttachmentService(JdbcTemplate jdbc, FileStorage storage, CurrentUserProvider currentUser,
                             CustomerDirectory customers, Clock clock) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.currentUser = currentUser;
        this.customers = customers;
        this.clock = clock;
    }

    public record AttachmentView(UUID id, AttachmentKind kind, String fileName, String contentType, long sizeBytes,
                                 String signedByName, UUID uploadedBy, String uploadedByName, Instant createdAt,
                                 boolean canDelete) {
    }

    public record Content(String fileName, String contentType, long sizeBytes, InputStream stream) {
    }

    /** What the caller may do on this job. Throws 404 when the caller may not see the job at all. */
    private record Access(CurrentUser me, UUID tenantId, UUID workOrderId, String jobStatus) {
        boolean office() {
            return me.role() == UserRole.ADMIN || me.role() == UserRole.MANAGER;
        }

        boolean technician() {
            return me.role() == UserRole.TECHNICIAN;
        }

        boolean customer() {
            return me.role() == UserRole.CUSTOMER;
        }

        boolean sees(AttachmentKind kind) {
            return !customer() || kind != AttachmentKind.FILE;
        }

        boolean jobOpen() {
            return "OPEN".equals(jobStatus) || "IN_PROGRESS".equals(jobStatus);
        }
    }

    @Transactional(readOnly = true)
    public List<AttachmentView> list(UUID workOrderId) {
        Access a = access(workOrderId);
        return jdbc.query("""
                SELECT at.id, at.kind, at.file_name, at.content_type, at.size_bytes, at.signed_by_name, at.uploaded_by,
                       u.full_name, at.created_at
                FROM work_order_attachments at
                LEFT JOIN users u ON u.id = at.uploaded_by AND u.tenant_id = at.tenant_id
                WHERE at.tenant_id = ? AND at.work_order_id = ?
                ORDER BY at.created_at, at.id""", (rs, n) -> {
                    AttachmentKind kind = AttachmentKind.valueOf(rs.getString(2));
                    UUID uploadedBy = rs.getObject(7, UUID.class);
                    return new AttachmentView(rs.getObject(1, UUID.class), kind, rs.getString(3), rs.getString(4),
                            rs.getLong(5), rs.getString(6), uploadedBy, a.customer() ? null : rs.getString(8),
                            rs.getTimestamp(9).toInstant(), canDelete(a, kind, uploadedBy));
                }, a.tenantId(), workOrderId).stream().filter(v -> a.sees(v.kind())).toList();
    }

    @Transactional
    public AttachmentView upload(UUID workOrderId, AttachmentKind kind, String originalName, byte[] bytes,
                                 String signedByName) {
        Access a = access(workOrderId);
        if (a.customer()) {
            throw new ResourceNotFoundException("Work order", workOrderId); // customers only look
        }
        if ("CANCELLED".equals(a.jobStatus())) {
            throw new BusinessRuleViolationException("This job is cancelled. Nothing can be added to it.");
        }
        switch (kind) {
            case FILE -> {
                if (!a.office()) {
                    throw new BusinessRuleViolationException("Only the office can attach documents. Add photos instead.");
                }
            }
            case SIGNATURE -> {
                if (!a.technician() && !a.office()) {
                    throw new BusinessRuleViolationException("Only staff can take a signature.");
                }
                if ("OPEN".equals(a.jobStatus())) {
                    throw new BusinessRuleViolationException("Start the job before taking the customer's signature.");
                }
                if (signedByName == null || signedByName.isBlank() || signedByName.length() > 150) {
                    throw new InvalidRequestException("Enter the name of the person who signed (up to 150 characters).");
                }
            }
            case PHOTO -> { }
        }
        if (bytes.length == 0) {
            throw new InvalidRequestException("The file is empty.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new InvalidRequestException("The file is larger than 10 MB.");
        }
        String type = FileTypes.detect(bytes).orElseThrow(() -> new InvalidRequestException(
                "Only JPEG, PNG or WebP pictures" + (kind == AttachmentKind.FILE ? " and PDF documents" : "") + " can be added."));
        if (kind != AttachmentKind.FILE && !FileTypes.isImage(type)) {
            throw new InvalidRequestException("Photos and signatures must be pictures (JPEG, PNG or WebP).");
        }
        if (kind != AttachmentKind.SIGNATURE) {
            Integer count = jdbc.queryForObject("""
                    SELECT count(*) FROM work_order_attachments
                    WHERE tenant_id = ? AND work_order_id = ? AND kind <> 'SIGNATURE'""",
                    Integer.class, a.tenantId(), workOrderId);
            if (count != null && count >= MAX_PER_JOB) {
                throw new BusinessRuleViolationException("A job can have at most " + MAX_PER_JOB + " photos and files.");
            }
        } else {
            // signing again replaces the earlier signature
            jdbc.query("SELECT storage_key FROM work_order_attachments WHERE tenant_id = ? AND work_order_id = ? AND kind = 'SIGNATURE'",
                    rs -> { deleteFileAfterCommit(rs.getString(1)); }, a.tenantId(), workOrderId);
            jdbc.update("DELETE FROM work_order_attachments WHERE tenant_id = ? AND work_order_id = ? AND kind = 'SIGNATURE'",
                    a.tenantId(), workOrderId);
        }

        UUID id = UUID.randomUUID();
        String key = "%s/%s/%s.%s".formatted(a.tenantId(), workOrderId, id, FileTypes.extension(type));
        String fileName = cleanName(originalName, kind, type);
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO work_order_attachments (id, tenant_id, work_order_id, kind, file_name, content_type,
                    size_bytes, sha256, storage_key, signed_by_name, uploaded_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, a.tenantId(), workOrderId, kind.name(), fileName, type, (long) bytes.length, sha256(bytes), key,
                kind == AttachmentKind.SIGNATURE ? signedByName.trim() : null, a.me().userId(), Timestamp.from(now));
        try {
            storage.put(key, bytes);
        } catch (IOException e) {
            throw new IllegalStateException("Could not store the file", e); // the row rolls back with the exception
        }
        // if anything later in this transaction fails, the stored bytes must not stay behind
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(key);
                }
            }
        });
        return new AttachmentView(id, kind, fileName, type, bytes.length,
                kind == AttachmentKind.SIGNATURE ? signedByName.trim() : null, a.me().userId(), null, now,
                canDelete(a, kind, a.me().userId()));
    }

    @Transactional(readOnly = true)
    public Content content(UUID workOrderId, UUID attachmentId) throws IOException {
        Access a = access(workOrderId);
        Row row = row(a, attachmentId);
        return new Content(row.fileName(), row.contentType(), row.size(), storage.get(row.storageKey()));
    }

    @Transactional
    public void delete(UUID workOrderId, UUID attachmentId) {
        Access a = access(workOrderId);
        Row row = row(a, attachmentId);
        if (!canDelete(a, row.kind(), row.uploadedBy())) {
            throw new BusinessRuleViolationException("You can't remove this file.");
        }
        jdbc.update("DELETE FROM work_order_attachments WHERE tenant_id = ? AND id = ?", a.tenantId(), attachmentId);
        deleteFileAfterCommit(row.storageKey());
    }

    private record Row(AttachmentKind kind, String fileName, String contentType, long size, String storageKey,
                       UUID uploadedBy) {
    }

    private Row row(Access a, UUID attachmentId) {
        List<Row> rows = jdbc.query("""
                SELECT kind, file_name, content_type, size_bytes, storage_key, uploaded_by
                FROM work_order_attachments WHERE tenant_id = ? AND work_order_id = ? AND id = ?""",
                (rs, n) -> new Row(AttachmentKind.valueOf(rs.getString(1)), rs.getString(2), rs.getString(3),
                        rs.getLong(4), rs.getString(5), rs.getObject(6, UUID.class)),
                a.tenantId(), a.workOrderId(), attachmentId);
        if (rows.isEmpty() || !a.sees(rows.get(0).kind())) {
            throw new ResourceNotFoundException("Attachment", attachmentId);
        }
        return rows.get(0);
    }

    private static boolean canDelete(Access a, AttachmentKind kind, UUID uploadedBy) {
        if (a.office()) {
            return true;
        }
        return a.technician() && kind == AttachmentKind.PHOTO && a.me().userId().equals(uploadedBy) && a.jobOpen();
    }

    private Access access(UUID workOrderId) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        String sql = switch (me.role()) {
            case ADMIN, MANAGER -> "SELECT w.status FROM work_orders w WHERE w.tenant_id = ? AND w.id = ?";
            case TECHNICIAN -> """
                    SELECT w.status FROM work_orders w
                    WHERE w.tenant_id = ? AND w.id = ? AND EXISTS (
                        SELECT 1 FROM work_order_assignments a
                        WHERE a.tenant_id = w.tenant_id AND a.work_order_id = w.id AND a.technician_id = ?
                          AND a.status IN ('PENDING', 'ACCEPTED'))""";
            case CUSTOMER -> "SELECT w.status FROM work_orders w WHERE w.tenant_id = ? AND w.id = ? AND w.customer_id = ?";
            default -> null;
        };
        if (sql == null) {
            throw new ResourceNotFoundException("Work order", workOrderId);
        }
        List<String> status = switch (me.role()) {
            case TECHNICIAN -> jdbc.queryForList(sql, String.class, tenantId, workOrderId, me.userId());
            case CUSTOMER -> {
                UUID customerId = customers.customerIdOfLogin(tenantId, me.userId())
                        .orElseThrow(() -> new ResourceNotFoundException("Work order", workOrderId));
                yield jdbc.queryForList(sql, String.class, tenantId, workOrderId, customerId);
            }
            default -> jdbc.queryForList(sql, String.class, tenantId, workOrderId);
        };
        if (status.isEmpty()) {
            throw new ResourceNotFoundException("Work order", workOrderId);
        }
        return new Access(me, tenantId, workOrderId, status.get(0));
    }

    private void deleteFileAfterCommit(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.delete(key);
            }
        });
    }

    /** Keep a readable name for people; strip paths and odd characters. It is never used to find the file. */
    static String cleanName(String original, AttachmentKind kind, String type) {
        String base = original == null ? "" : original.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();
        if (base.isEmpty() || kind == AttachmentKind.SIGNATURE) {
            base = (kind == AttachmentKind.SIGNATURE ? "signature" : kind == AttachmentKind.PHOTO ? "photo" : "file")
                    + "." + FileTypes.extension(type);
        }
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
