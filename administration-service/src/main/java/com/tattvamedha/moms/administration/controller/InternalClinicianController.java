package com.tattvamedha.moms.administration.controller;

import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.entity.StaffDepartmentAssignment;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import com.tattvamedha.moms.administration.repository.StaffDepartmentAssignmentRepository;
import com.tattvamedha.moms.administration.repository.StaffHospitalAssignmentRepository;
import com.tattvamedha.moms.administration.repository.StaffRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service lookup used by appointment, treatment, laboratory and other clinical services to validate
 * that a staff member is an active clinician assigned to a hospital (and optionally a department) before a
 * schedule, encounter or result is attributed to them. Only internal service tokens may call it.
 */
@RestController
@RequestMapping("/api/v1/administration/internal/clinicians")
public class InternalClinicianController {

    private final StaffRepository staff;
    private final StaffHospitalAssignmentRepository hospitalAssignments;
    private final StaffDepartmentAssignmentRepository departmentAssignments;
    private final com.tattvamedha.moms.administration.repository.StaffProfessionalProfileRepository profiles;

    public InternalClinicianController(StaffRepository staff, StaffHospitalAssignmentRepository hospitalAssignments,
                                       StaffDepartmentAssignmentRepository departmentAssignments,
                                       com.tattvamedha.moms.administration.repository.StaffProfessionalProfileRepository profiles) {
        this.staff = staff;
        this.hospitalAssignments = hospitalAssignments;
        this.departmentAssignments = departmentAssignments;
        this.profiles = profiles;
    }

    /**
     * Phase 23: what a signed clinical document prints under the doctor's name — specialty and professional
     * registration, as recorded in the staff's professional profile (nothing is invented when it is missing).
     */
    @GetMapping("/{staffId}/signature-block")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<SignatureBlock> signatureBlock(@PathVariable UUID staffId, @RequestParam UUID tenantId) {
        Staff s = staff.findByIdAndDeletedFalse(staffId).orElse(null);
        if (s == null || !Objects.equals(s.getTenantId(), tenantId)) {
            return ResponseEntity.notFound().build();
        }
        var p = profiles.findByStaffId(staffId).orElse(null);
        return ResponseEntity.ok(new SignatureBlock(s.getId(), s.getDisplayName(), s.getStaffType().name(),
                p == null ? null : p.getPrimarySpecialty(), p == null ? null : p.getRegistrationCouncil(),
                p == null ? null : p.getRegistrationNumber(), p != null && p.isVerified()));
    }

    public record SignatureBlock(UUID staffId, String displayName, String staffType, String specialty, String registrationCouncil,
                                 String registrationNumber, boolean registrationVerified) {
    }

    @GetMapping("/{staffId}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<ClinicianReference> clinician(@PathVariable UUID staffId,
                                                        @RequestParam UUID tenantId,
                                                        @RequestParam UUID hospitalId) {
        Staff s = staff.findByIdAndDeletedFalse(staffId).orElse(null);
        if (s == null || !Objects.equals(s.getTenantId(), tenantId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(reference(s, hospitalId));
    }

    /**
     * Of the given staff, those who may be offered for the hospital (and department) right now: active, of an allowed
     * staff type, assigned to the hospital and, when a department is given, to that department. One call for a whole
     * list, so appointment booking never asks per doctor.
     */
    @PostMapping("/eligible")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public List<UUID> eligible(@RequestBody EligibilityQuery q) {
        if (q == null || q.tenantId() == null || q.hospitalId() == null || q.staffIds() == null || q.staffIds().isEmpty()) {
            return List.of();
        }
        List<UUID> out = new java.util.ArrayList<>();
        for (Staff s : staff.findAllById(new java.util.LinkedHashSet<>(q.staffIds()))) {
            if (s.isDeleted() || !Objects.equals(s.getTenantId(), q.tenantId())) continue;
            ClinicianReference r = reference(s, q.hospitalId());
            boolean typeOk = q.staffTypes() == null || q.staffTypes().isEmpty() || q.staffTypes().contains(s.getStaffType().name());
            if (r.active() && r.hospitalAssigned() && typeOk
                    && (q.departmentId() == null || r.departmentIds().contains(q.departmentId()))) {
                out.add(s.getId());
            }
        }
        return out;
    }

    /**
     * Hospital and department membership use the same rule as the staff directory: the primary assignment on the
     * staff record or an active assignment row.
     */
    private ClinicianReference reference(Staff s, UUID hospitalId) {
        UUID staffId = s.getId();
        boolean primaryHere = Objects.equals(s.getPrimaryHospitalId(), hospitalId);
        boolean hospitalAssigned = primaryHere
                || hospitalAssignments.findFirstByStaffIdAndHospitalIdAndActiveTrue(staffId, hospitalId).isPresent();
        java.util.LinkedHashSet<UUID> departments = new java.util.LinkedHashSet<>();
        if (primaryHere && s.getPrimaryDepartmentId() != null) {
            departments.add(s.getPrimaryDepartmentId());
        }
        departmentAssignments.findAllByStaffIdAndActiveTrue(staffId).stream()
                .filter(a -> Objects.equals(a.getHospitalId(), hospitalId))
                .map(StaffDepartmentAssignment::getDepartmentId)
                .forEach(departments::add);
        return new ClinicianReference(s.getId(), s.getTenantId(), s.getDisplayName(), s.getStaffType(),
                s.getStatus(), s.getStatus() == StaffStatus.ACTIVE, hospitalAssigned, List.copyOf(departments));
    }

    public record EligibilityQuery(UUID tenantId, UUID hospitalId, UUID departmentId, List<UUID> staffIds, List<String> staffTypes) {
    }

    /** Minimal clinician reference; no personal contact data leaves administration-service. */
    public record ClinicianReference(UUID staffId, UUID tenantId, String displayName, StaffType staffType,
                                     StaffStatus status, boolean active, boolean hospitalAssigned,
                                     List<UUID> departmentIds) {
    }
}
