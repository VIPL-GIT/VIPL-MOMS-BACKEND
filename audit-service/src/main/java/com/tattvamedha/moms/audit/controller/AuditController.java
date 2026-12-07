package com.tattvamedha.moms.audit.controller;

import com.tattvamedha.moms.audit.dto.response.AuditRecordResponse;
import com.tattvamedha.moms.audit.entity.enums.AuditCategory;
import com.tattvamedha.moms.audit.service.AuditStoreService;
import com.tattvamedha.moms.audit.service.AuditStoreService.IncomingAuditEvent;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "Audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditStoreService service;

    @GetMapping("/records")
    @Operation(summary = "Search the audit trail (append-only)")
    @PreAuthorize("hasAuthority('audit.read')")
    public ApiResponse<PageResponse<AuditRecordResponse>> search(
            @RequestParam(required = false) AuditCategory category, @RequestParam(required = false) String action,
            @RequestParam(required = false) UUID patientId, @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String entityType, @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.search(category, action, patientId, actorId, entityType, entityId, from, to, page, size));
    }

    @GetMapping("/records/feed")
    @Operation(summary = "Search the audit trail page by page with a cursor (no total; fast at any depth)")
    @PreAuthorize("hasAuthority('audit.read')")
    public ApiResponse<com.tattvamedha.moms.common.api.CursorPage<AuditRecordResponse>> feed(
            @RequestParam(required = false) AuditCategory category, @RequestParam(required = false) String action,
            @RequestParam(required = false) UUID patientId, @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String entityType, @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.feed(category, action, patientId, actorId, entityType, entityId, from, to, cursor, size));
    }

    @GetMapping("/patients/{patientId}/access-log")
    @Operation(summary = "Who accessed or acted on this patient's records")
    @PreAuthorize("hasAnyAuthority('audit.read', 'audit.patient-access.read')")
    public ApiResponse<PageResponse<AuditRecordResponse>> patientAccess(@PathVariable UUID patientId,
                                                                        @RequestParam(defaultValue = "0") int page,
                                                                        @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.patientAccessLog(patientId, page, size));
    }

    @PostMapping("/internal/events")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> ingest(@Valid @RequestBody IncomingAuditEvent event) {
        service.ingest(event);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }
}
