package com.tattvamedha.moms.hospital.licensing;

import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.entity.enums.HospitalStatus;
import com.tattvamedha.moms.hospital.integration.licensing.HospitalLicenseClient;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import com.tattvamedha.moms.hospital.security.JwtActorResolver;
import com.tattvamedha.moms.hospital.service.HospitalAuditService;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * A hospital's licence: see it, and release it when the hospital is closed or archived (an authorised, audited
 * release; disabling a hospital never releases its licence by itself). The hospital and all its records stay.
 */
@RestController
public class HospitalLicenseController {

    private final HospitalRepository hospitals;
    private final HospitalAccessGuard guard;
    private final JwtActorResolver actors;
    private final HospitalLicenseClient licenses;
    private final HospitalAuditService audit;

    public HospitalLicenseController(HospitalRepository hospitals, HospitalAccessGuard guard, JwtActorResolver actors,
                                     HospitalLicenseClient licenses, HospitalAuditService audit) {
        this.hospitals = hospitals;
        this.guard = guard;
        this.actors = actors;
        this.licenses = licenses;
        this.audit = audit;
    }

    public record ReleaseRequest(String reason) {
    }

    @GetMapping("/api/v1/hospitals/{id}/license")
    @PreAuthorize("hasAuthority('hospital.read')")
    public HospitalLicenseClient.Holding license(@PathVariable UUID id, Authentication a) {
        CurrentActor actor = actors.resolve(a);
        Hospital h = hospital(id);
        guard.requireHospitalRead(actor, h);
        if (!licenses.enabled()) return new HospitalLicenseClient.Holding(false, null, null, null, null);
        return licenses.holding(h.getTenantId(), h.getId());
    }

    @PostMapping("/api/v1/hospitals/{id}/license/release")
    @PreAuthorize("hasAuthority('hospital.license.release')")
    @Transactional
    public Map<String, Object> release(@PathVariable UUID id, @RequestBody ReleaseRequest r, Authentication a) {
        CurrentActor actor = actors.resolve(a);
        Hospital h = hospital(id);
        guard.requireTenantScope(actor, h.getTenantId());
        if (h.getStatus() != HospitalStatus.CLOSED && h.getStatus() != HospitalStatus.ARCHIVED) {
            throw new MomsException(HttpStatus.CONFLICT, "HOSPITAL_NOT_CLOSED",
                    "Close the hospital first. A licence can only be released from a closed or archived hospital.");
        }
        if (r == null || r.reason() == null || r.reason().isBlank()) {
            throw new MomsException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Enter a reason.");
        }
        boolean released = licenses.release(h.getTenantId(), h.getId(), "RELEASED", r.reason().trim(), actor.userId());
        if (!released) throw new MomsException(HttpStatus.CONFLICT, "NO_LICENSE", "This hospital does not hold a licence.");
        audit.record(h, actor.userId(), "HOSPITAL_LICENSE_RELEASED", "Hospital", h.getId(), "Licence released: " + r.reason().trim());
        return Map.of("released", true);
    }

    private Hospital hospital(UUID id) {
        // Archived hospitals are flagged deleted; their licence can still be released.
        return hospitals.findById(id).orElseThrow(() -> new MomsException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Hospital not found"));
    }
}
