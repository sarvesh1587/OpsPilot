package com.opspilot.attachment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Attachments of one work order, for every organization role (D-078). The rules for who may see, add and delete live
 * in {@link AttachmentService}; this class only speaks HTTP.
 */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER')")
public class AttachmentController {

    private final AttachmentService service;

    public AttachmentController(AttachmentService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/work-orders/{id}/attachments")
    public List<AttachmentService.AttachmentView> list(@PathVariable UUID id) {
        return service.list(id);
    }

    /** multipart/form-data: file, kind (PHOTO | FILE | SIGNATURE), signedByName for a signature. */
    @PostMapping(path = "/api/v1/work-orders/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AttachmentService.AttachmentView upload(@PathVariable UUID id, @RequestParam("file") MultipartFile file,
                                                   @RequestParam("kind") AttachmentKind kind,
                                                   @RequestParam(value = "signedByName", required = false) String signedByName)
            throws IOException {
        return service.upload(id, kind, file.getOriginalFilename(), file.getBytes(), signedByName);
    }

    @GetMapping("/api/v1/work-orders/{id}/attachments/{attachmentId}/content")
    public ResponseEntity<InputStreamResource> content(@PathVariable UUID id, @PathVariable UUID attachmentId)
            throws IOException {
        AttachmentService.Content c = service.content(id, attachmentId);
        // pictures can be shown in the page; anything else is always downloaded, never rendered by the browser
        ContentDisposition disposition = (c.contentType().startsWith("image/") ? ContentDisposition.inline()
                : ContentDisposition.attachment()).filename(c.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(c.contentType()))
                .contentLength(c.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noStore())
                .body(new InputStreamResource(c.stream()));
    }

    @DeleteMapping("/api/v1/work-orders/{id}/attachments/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @PathVariable UUID attachmentId) {
        service.delete(id, attachmentId);
    }
}
