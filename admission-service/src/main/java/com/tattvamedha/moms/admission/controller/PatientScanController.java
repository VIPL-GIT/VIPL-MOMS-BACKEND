package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.AdmissionWristband;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.repository.AdmissionRepository;
import com.tattvamedha.moms.admission.repository.AdmissionWristbandRepository;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 25b (internal, for the patient-card scan in healthcare-consumer-service): which patient a wristband belongs
 * to, and the patient's current admission at this hospital. Grants nothing: the calling service applies the
 * scanning user's own access rules. Ward coverage is not needed here because no clinical data is returned.
 */
@RestController
@RequestMapping("/api/v1/admissions/internal/patient-scan")
@RequiredArgsConstructor
public class PatientScanController {

    private final AdmissionWristbandRepository wristbands;
    private final AdmissionRepository admissions;
    private final ScopeResolver scopes;

    public record ScanAdmission(UUID patientId, UUID admissionId, String admissionNumber, String status, String wardName,
                                String bedNumber, String wristbandStatus) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ApiResponse<ScanAdmission> resolve(@RequestParam(required = false) String wristband, @RequestParam(required = false) UUID patientId) {
        Scope scope = scopes.hospitalScope();
        if (wristband != null && !wristband.isBlank()) {
            String code = wristband.trim().toUpperCase(Locale.ROOT);
            String token = code.startsWith("WB1.") ? code.substring(4) : null;
            AdmissionWristband w = token == null ? null : wristbands.findByToken(token)
                    .filter(x -> x.getTenantId().equals(scope.tenantId()) && x.getHospitalId().equals(scope.hospitalId()))
                    .orElse(null);
            if (w == null) {
                return ApiResponse.ok(null);
            }
            Admission a = w.getAdmission();
            return ApiResponse.ok(view(a, w.getStatus().name()));
        }
        if (patientId == null) {
            return ApiResponse.ok(null);
        }
        return ApiResponse.ok(admissions.findAll((root, q, cb) -> cb.and(cb.equal(root.get("tenantId"), scope.tenantId()),
                        cb.equal(root.get("hospitalId"), scope.hospitalId()), cb.equal(root.get("patientId"), patientId),
                        root.get("status").in(EnumSet.of(AdmissionStatus.ADMITTED, AdmissionStatus.DISCHARGE_INITIATED))))
                .stream().max(Comparator.comparing(Admission::getAdmittedAt)).map(a -> view(a, null)).orElse(null));
    }

    private static ScanAdmission view(Admission a, String wristbandStatus) {
        return new ScanAdmission(a.getPatientId(), a.getId(), a.getAdmissionNumber(), a.getStatus().name(),
                a.getWard() == null ? null : a.getWard().getName(), a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(),
                wristbandStatus);
    }
}
