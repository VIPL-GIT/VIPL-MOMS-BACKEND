package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.common.files.FileReferenceClient.FileRef;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Used by business services (through {@code FileReferenceClient}) to link and unlink files; service tokens only. */
@RestController
@RequestMapping("/api/v1/files/internal")
public class InternalFileController {

    private final FileService files;

    public InternalFileController(FileService files) {
        this.files = files;
    }

    public record AttachRequest(String category, UUID ownerId, UUID subjectPatientId) {
    }

    public record OwnerRequest(UUID ownerId) {
    }

    public record PatientReleaseRequest(String category, UUID ownerId, UUID patientId) {
    }

    public record RetireRequest(UUID ownerId) {
    }

    @PostMapping("/{id}/attach")
    @PreAuthorize("hasAuthority('internal.service')")
    public FileRef attach(@PathVariable UUID id, @RequestBody AttachRequest request, HttpServletRequest http) {
        return files.attach(id, request.category(), request.ownerId(), request.subjectPatientId(), scope(http)).ref();
    }

    @PostMapping("/{id}/retire")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> retire(@PathVariable UUID id, @RequestBody RetireRequest request, HttpServletRequest http) {
        files.retire(id, request.ownerId(), scope(http));
        return Map.of("status", "RETIRED");
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> confirm(@PathVariable UUID id, @RequestBody OwnerRequest request, HttpServletRequest http) {
        files.confirm(id, request.ownerId(), scope(http));
        return Map.of("status", "CONFIRMED");
    }

    @PostMapping("/{id}/release")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> release(@PathVariable UUID id, @RequestBody OwnerRequest request, HttpServletRequest http) {
        files.release(id, request.ownerId(), scope(http));
        return Map.of("status", "RELEASED");
    }

    @PostMapping("/release-to-patient")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> releaseToPatient(@RequestBody PatientReleaseRequest request, HttpServletRequest http) {
        return Map.of("released", files.releaseToPatient(request.category(), request.ownerId(), request.patientId(), scope(http)));
    }

    /** Organisation from the caller's header (required); hospital optional (organisation logos have none). */
    private static Scope scope(HttpServletRequest http) {
        UUID tenant = uuid(http.getHeader(ScopeResolver.TENANT_HEADER));
        if (tenant == null) {
            throw new BusinessRuleException("SCOPE_HEADERS_REQUIRED", "Internal calls must carry X-Tenant-Id");
        }
        return new Scope(tenant, uuid(http.getHeader(ScopeResolver.HOSPITAL_HEADER)), ActorResolver.current());
    }

    private static UUID uuid(String v) {
        try {
            return v == null || v.isBlank() ? null : UUID.fromString(v.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** A file of a category whose owning service checks access (telemedicine attachments). Service tokens only. */
    @org.springframework.web.bind.annotation.GetMapping("/{id}/content")
    @PreAuthorize("hasAuthority('internal.service')")
    public org.springframework.http.ResponseEntity<byte[]> content(@PathVariable UUID id,
                                                                   @org.springframework.web.bind.annotation.RequestParam String category,
                                                                   @org.springframework.web.bind.annotation.RequestParam UUID ownerId,
                                                                   HttpServletRequest http) throws java.io.IOException {
        FileService.Content c = files.internalContent(id, category, ownerId, scope(http).tenantId());
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(c.contentType()))
                .body(java.nio.file.Files.readAllBytes(c.path()));
    }

    /** Public discovery: a published logo / department picture / doctor photo (service tokens only). */
    @org.springframework.web.bind.annotation.GetMapping("/{id}/public-image")
    @PreAuthorize("hasAuthority('internal.service')")
    public org.springframework.http.ResponseEntity<byte[]> publicImage(@PathVariable UUID id,
                                                                       @org.springframework.web.bind.annotation.RequestParam String category,
                                                                       @org.springframework.web.bind.annotation.RequestParam UUID ownerId,
                                                                       @org.springframework.web.bind.annotation.RequestParam(defaultValue = "true") boolean thumbnail)
            throws java.io.IOException {
        FileService.Content c = files.publicImage(id, category, ownerId, thumbnail);
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(c.contentType()))
                .body(java.nio.file.Files.readAllBytes(c.path()));
    }
}
