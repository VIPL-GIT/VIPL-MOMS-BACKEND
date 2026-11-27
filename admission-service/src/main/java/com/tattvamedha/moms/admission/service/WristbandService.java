package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.NursingDtos.ScanRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.ScanResult;
import com.tattvamedha.moms.admission.dto.NursingDtos.WristbandView;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.AdmissionWristband;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.WristbandStatus;
import com.tattvamedha.moms.admission.repository.AdmissionRepository;
import com.tattvamedha.moms.admission.repository.AdmissionWristbandRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admission wristbands. The scannable code is {@code WB1.} + a random token issued here; it identifies one
 * admission's band and nothing else (no UHID, no clinical data, no credentials). Scanning identifies the patient but
 * never grants access on its own: the scanner's coverage of the patient's current ward is checked every time.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WristbandService {

    static final String PREFIX = "WB1.";
    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<AdmissionStatus> ACTIVE = EnumSet.of(AdmissionStatus.ADMITTED, AdmissionStatus.DISCHARGE_INITIATED);

    private final AdmissionWristbandRepository wristbands;
    private final AdmissionRepository admissions;
    private final NursingService nursing;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final AccessRefusalAudit refusals;

    /** Issues the first band, or replaces the current one (the old code stops working at once). */
    @Transactional
    public WristbandView issue(UUID admissionId, String reason) {
        Scope scope = scopes.hospitalScope();
        Admission a = admissions.lockById(admissionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        if (!ACTIVE.contains(a.getStatus())) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "Wristbands are issued only for active admissions.");
        }
        var current = wristbands.lockByAdmissionAndStatus(a.getId(), WristbandStatus.ACTIVE);
        if (current.isPresent()) {
            if (reason == null || reason.isBlank()) {
                throw new BusinessRuleException("REPLACEMENT_REASON_REQUIRED", "Say why the wristband is being replaced (for example damaged or unreadable).");
            }
            AdmissionWristband old = current.get();
            old.setStatus(WristbandStatus.REPLACED);
            old.setEndedAt(nursing.now());
            old.setEndedBy(scope.actor().auditId());
            old.setEndReason(reason.trim());
            wristbands.saveAndFlush(old); // the partial unique index allows one ACTIVE band per admission
        }
        AdmissionWristband w = new AdmissionWristband();
        w.setTenantId(scope.tenantId());
        w.setHospitalId(scope.hospitalId());
        w.setAdmission(a);
        w.setPatientId(a.getPatientId());
        w.setToken(newToken());
        w.setStatus(WristbandStatus.ACTIVE);
        w.setIssuedAt(nursing.now());
        w.setIssuedBy(scope.actor().auditId());
        w.setIssuedByName(ActorResolver.currentDisplayName());
        wristbands.saveAndFlush(w);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE,
                current.isPresent() ? "WRISTBAND_REPLACED" : "WRISTBAND_ISSUED", "Admission", a.getId(), a.getPatientId(),
                current.isPresent() ? reason.trim() : null);
        return view(scope, w, true);
    }

    @Transactional
    public WristbandView printed(UUID wristbandId) {
        Scope scope = scopes.hospitalScope();
        AdmissionWristband w = band(scope, wristbandId);
        if (w.getStatus() != WristbandStatus.ACTIVE || !ACTIVE.contains(w.getAdmission().getStatus())) {
            throw new InvalidStateTransitionException("WRISTBAND_NOT_ACTIVE", "Only the current wristband of an active admission can be printed.");
        }
        w.setPrintCount(w.getPrintCount() + 1);
        w.setLastPrintedAt(nursing.now());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, w.getPrintCount() == 1 ? "WRISTBAND_PRINTED" : "WRISTBAND_REPRINTED",
                "Admission", w.getAdmission().getId(), w.getPatientId(), "print " + w.getPrintCount());
        return view(scope, w, true);
    }

    @Transactional
    public WristbandView revoke(UUID wristbandId, String reason) {
        Scope scope = scopes.hospitalScope();
        AdmissionWristband w = band(scope, wristbandId);
        if (w.getStatus() != WristbandStatus.ACTIVE) {
            throw new InvalidStateTransitionException("WRISTBAND_NOT_ACTIVE", "This wristband is already " + w.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        end(w, WristbandStatus.REVOKED, scope.actor().auditId(), reason.trim());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "WRISTBAND_REVOKED", "Admission",
                w.getAdmission().getId(), w.getPatientId(), reason.trim());
        return view(scope, w, false);
    }

    /** Called when an admission closes (discharge, cancellation): its band stops resolving. */
    @Transactional
    public void revokeForClosedAdmission(UUID admissionId, UUID actor, String reason) {
        wristbands.findByAdmission_IdAndStatus(admissionId, WristbandStatus.ACTIVE).ifPresent(w -> end(w, WristbandStatus.REVOKED, actor, reason));
    }

    private void end(AdmissionWristband w, WristbandStatus status, UUID by, String reason) {
        w.setStatus(status);
        w.setEndedAt(nursing.now());
        w.setEndedBy(by);
        w.setEndReason(reason);
    }

    @Transactional(readOnly = true)
    public List<WristbandView> forAdmission(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(admissionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        PatientBits p = patientBits(scope, a.getPatientId());
        return wristbands.findByAdmission_IdOrderByIssuedAtDesc(a.getId()).stream()
                .map(w -> view(w, w.getStatus() == WristbandStatus.ACTIVE && ACTIVE.contains(a.getStatus()), p)).toList();
    }

    /**
     * Resolves a scanned code (or a manual identification with a reason) to the patient, after checking the band is
     * current, the admission is open, it belongs to this hospital, and the scanner covers the patient's ward now.
     */
    @Transactional
    public ScanResult scan(ScanRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a;
        boolean manual;
        if (r.code() != null && !r.code().isBlank()) {
            manual = false;
            String code = r.code().trim();
            String token = code.toUpperCase(Locale.ROOT).startsWith(PREFIX) ? code.substring(PREFIX.length()).toUpperCase(Locale.ROOT) : null;
            AdmissionWristband w = token == null ? null : wristbands.findByToken(token)
                    .filter(x -> x.getTenantId().equals(scope.tenantId()) && x.getHospitalId().equals(scope.hospitalId()))
                    .orElse(null);
            if (w == null) {
                denied(scope, null, "UNKNOWN");
                throw new ResourceNotFoundException("WRISTBAND_NOT_RECOGNISED",
                        "This code is not a current wristband of this hospital. Check the band, or identify the patient manually.");
            }
            a = w.getAdmission();
            if (w.getStatus() == WristbandStatus.REPLACED) {
                denied(scope, a, "REPLACED");
                throw new InvalidStateTransitionException("WRISTBAND_REPLACED",
                        "This wristband was replaced. Use the patient's current band and remove the old one.");
            }
            if (w.getStatus() == WristbandStatus.REVOKED || !ACTIVE.contains(a.getStatus())) {
                denied(scope, a, "REVOKED_OR_CLOSED");
                throw new InvalidStateTransitionException("WRISTBAND_NOT_ACTIVE",
                        "This wristband belongs to a closed admission or was revoked. It cannot be used for care.");
            }
        } else {
            if (r.admissionId() == null || r.manualReason() == null || r.manualReason().isBlank()) {
                throw new BusinessRuleException("SCAN_OR_REASON_REQUIRED",
                        "Scan the wristband, or choose the patient and say why the band could not be scanned.");
            }
            manual = true;
            a = admissions.findByIdAndTenantIdAndHospitalId(r.admissionId(), scope.tenantId(), scope.hospitalId())
                    .orElseThrow(() -> new ResourceNotFoundException("Admission"));
            if (!ACTIVE.contains(a.getStatus())) {
                throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This admission is closed.");
            }
        }
        try {
            nursing.requireCareAccess(scope, a);
        } catch (ScopeViolationException e) {
            denied(scope, a, "NOT_ON_WARD_COVERAGE");
            throw e;
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS,
                manual ? "PATIENT_IDENTIFIED_MANUALLY" : "WRISTBAND_SCANNED", "Admission", a.getId(), a.getPatientId(),
                manual ? r.manualReason().trim() : null);
        PatientBits p = patientBits(scope, a.getPatientId());
        boolean care = scope.actor().hasAny("admission.nursing.manage", "treatment.medication.administer");
        return new ScanResult(a.getId(), a.getAdmissionNumber(), a.getPatientId(), a.getPatientName(), a.getPatientUhid(), p.gender(),
                p.dateOfBirth(), a.getEncounterId(), a.getWard() == null ? null : a.getWard().getId(),
                a.getWard() == null ? null : a.getWard().getName(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getRoomNumber(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(), a.getStatus().name(), manual, care);
    }

    private void denied(Scope scope, Admission a, String why) {
        refusals.refused(scope.tenantId(), scope.hospitalId(), "WRISTBAND_SCAN_REFUSED", "Admission",
                a == null ? null : a.getId(), a == null ? null : a.getPatientId(), why);
    }

    private AdmissionWristband band(Scope scope, UUID id) {
        return wristbands.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Wristband"));
    }

    private record PatientBits(String gender, LocalDate dateOfBirth) {
    }

    /** Gender and date of birth for the identity check; the band still works if the registry is briefly unreachable. */
    private PatientBits patientBits(Scope scope, UUID patientId) {
        try {
            var p = references.activePatient(scope, patientId);
            return new PatientBits(p.gender(), p.dateOfBirth());
        } catch (RuntimeException e) {
            log.warn("Patient details unavailable for wristband patientId={}: {}", patientId, e.getMessage());
            return new PatientBits(null, null);
        }
    }

    private WristbandView view(Scope scope, AdmissionWristband w, boolean showCode) {
        return view(w, showCode, patientBits(scope, w.getPatientId()));
    }

    private static WristbandView view(AdmissionWristband w, boolean showCode, PatientBits p) {
        Admission a = w.getAdmission();
        return new WristbandView(w.getId(), a.getId(), showCode ? PREFIX + w.getToken() : null, w.getStatus(), w.getIssuedAt(),
                w.getIssuedByName(), w.getPrintCount(), w.getLastPrintedAt(), w.getEndedAt(), w.getEndReason(), a.getPatientName(),
                a.getPatientUhid(), a.getAdmissionNumber(), null, a.getWard() == null ? null : a.getWard().getName(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getRoomNumber(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(), p.gender(), p.dateOfBirth());
    }

    static String newToken() {
        char[] c = new char[24];
        for (int i = 0; i < c.length; i++) {
            c[i] = ALPHABET[RANDOM.nextInt(ALPHABET.length)];
        }
        return new String(c);
    }
}
