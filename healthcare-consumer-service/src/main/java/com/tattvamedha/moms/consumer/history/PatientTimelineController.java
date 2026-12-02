package com.tattvamedha.moms.consumer.history;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.consumer.selfservice.PatientAppLinkService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Unified clinical timeline of a patient (newest first, cursor paging, at most 100 events per page). */
@RestController
public class PatientTimelineController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final PatientTimelineService timeline;
    private final PatientAppLinkService links;

    public PatientTimelineController(PatientTimelineService timeline, PatientAppLinkService links) {
        this.timeline = timeline;
        this.links = links;
    }

    /**
     * Staff: {@code categories} is a comma-separated list (CONSULTATION, DIAGNOSIS, PRESCRIPTION, INVESTIGATION,
     * ADMISSION, PROCEDURE, MEDICATION, BILLING, DOCUMENT, APPOINTMENT ...); {@code from}/{@code to} are dates (IST).
     */
    @GetMapping("/api/v1/healthcare-consumers/patients/{patientId}/timeline")
    @PreAuthorize("hasAuthority('patient.history.view')")
    public ApiResponse<PatientTimelineService.Timeline> staff(@PathVariable UUID patientId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String categories,
            @RequestParam(required = false) UUID hospitalId,
            @RequestParam(required = false) UUID encounterId,
            @RequestParam(required = false) UUID admissionId,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(timeline.forStaff(patientId, cursor, start(from), to == null ? null : start(to.plusDays(1)),
                categories, hospitalId, encounterId, admissionId, size));
    }

    /** MOMS Patient app: only a patient linked to the signed-in account; only patient-appropriate events. */
    @GetMapping("/api/v1/healthcare-consumers/me/patients/{patientId}/timeline")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PatientTimelineService.Timeline> patientApp(@PathVariable UUID patientId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String categories,
            @RequestParam(defaultValue = "20") int size) {
        var link = links.mine().stream().filter(l -> l.patientId().equals(patientId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PATIENT_NOT_FOUND",
                        "This patient is not linked to your app. Link your hospital record first."));
        return ApiResponse.ok(timeline.forPatientApp(link.tenantId(), patientId, cursor, categories, size));
    }

    private static Instant start(LocalDate d) {
        return d == null ? null : d.atStartOfDay(IST).toInstant();
    }
}
