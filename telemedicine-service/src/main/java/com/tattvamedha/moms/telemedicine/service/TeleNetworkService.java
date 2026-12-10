package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceInUseException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.FacilityRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.FacilityResponse;
import com.tattvamedha.moms.telemedicine.entity.TeleFacility;
import com.tattvamedha.moms.telemedicine.entity.enums.FacilityLevel;
import com.tattvamedha.moms.telemedicine.repository.TeleFacilityRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The organisation's hub-and-spoke network: which MOMS hospital is a Medical College, District Hospital, CHC, PHC or
 * Ayushman Arogya Mandir, and which hub each one escalates to. Phase 2 (spoke-to-hub referrals and specialist
 * rosters) routes through this network.
 */
@Service
public class TeleNetworkService {

    private final TeleFacilityRepository facilities;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    public TeleNetworkService(TeleFacilityRepository facilities, ScopeResolver scopes, AuditPublisher audit) {
        this.facilities = facilities;
        this.scopes = scopes;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<FacilityResponse> list() {
        UUID tenantId = scopes.tenantScope();
        List<TeleFacility> all = facilities.findByTenantIdOrderByFacilityLevelAscHospitalNameAsc(tenantId);
        Map<UUID, TeleFacility> byHospital = new HashMap<>();
        Map<UUID, Long> spokes = new HashMap<>();
        for (TeleFacility f : all) {
            byHospital.put(f.getHospitalId(), f);
            if (f.getParentHospitalId() != null && f.isActive()) {
                spokes.merge(f.getParentHospitalId(), 1L, Long::sum);
            }
        }
        return all.stream().map(f -> FacilityResponse.of(f,
                f.getParentHospitalId() == null || !byHospital.containsKey(f.getParentHospitalId()) ? null
                        : byHospital.get(f.getParentHospitalId()).getHospitalName(),
                spokes.getOrDefault(f.getHospitalId(), 0L))).toList();
    }

    /** Places a hospital in the network, or updates its place. The hospital must belong to the organisation. */
    @Transactional
    public FacilityResponse save(UUID hospitalId, FacilityRequest r) {
        UUID tenantId = scopes.tenantScope();
        if (!tenantId.equals(scopes.tenantOfHospital(hospitalId))) {
            throw new ResourceNotFoundException("Hospital");
        }
        TeleFacility f = facilities.findByTenantIdAndHospitalId(tenantId, hospitalId).orElseGet(() -> {
            TeleFacility n = new TeleFacility();
            n.setTenantId(tenantId);
            n.setHospitalId(hospitalId);
            return n;
        });
        TeleFacility parent = null;
        if (r.parentHospitalId() != null) {
            parent = facilities.findByTenantIdAndHospitalId(tenantId, r.parentHospitalId())
                    .orElseThrow(() -> new BusinessRuleException("HUB_NOT_IN_NETWORK",
                            "Add the hub facility to the telemedicine network first."));
        }
        boolean active = r.active() == null || r.active();
        boolean hub = r.hub() != null ? r.hub() : defaultHub(r.facilityLevel());
        validateParent(hospitalId, r.facilityLevel(), parent, tenantId);
        if (f.getId() != null && (!active || !hub) && facilities.countByTenantIdAndParentHospitalIdAndActiveTrue(tenantId, hospitalId) > 0) {
            throw new ResourceInUseException("HUB_HAS_SPOKES",
                    "Other facilities escalate to this one. Move them to another hub first.");
        }
        f.setHospitalName(r.hospitalName().trim());
        f.setFacilityLevel(r.facilityLevel());
        f.setParentHospitalId(r.parentHospitalId());
        f.setHub(hub);
        f.setHfrId(blankToNull(r.hfrId()));
        f.setDistrict(blankToNull(r.district()));
        f.setActive(active);
        if (r.pmjayEmpanelled() != null) {
            f.setPmjayEmpanelled(r.pmjayEmpanelled());
        }
        if (r.aamDesignated() != null) {
            f.setAamDesignated(r.aamDesignated());
        }
        f = facilities.saveAndFlush(f);
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "TELE_NETWORK_FACILITY_SAVED", "TeleFacility",
                f.getId(), null, "Telemedicine network: " + f.getHospitalName() + " as " + f.getFacilityLevel());
        return FacilityResponse.of(f, parent == null ? null : parent.getHospitalName(),
                facilities.countByTenantIdAndParentHospitalIdAndActiveTrue(tenantId, hospitalId));
    }

    @Transactional
    public void remove(UUID hospitalId) {
        UUID tenantId = scopes.tenantScope();
        TeleFacility f = facilities.findByTenantIdAndHospitalId(tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Telemedicine facility"));
        if (facilities.countByTenantIdAndParentHospitalIdAndActiveTrue(tenantId, hospitalId) > 0) {
            throw new ResourceInUseException("HUB_HAS_SPOKES", "Other facilities escalate to this one. Move them to another hub first.");
        }
        facilities.delete(f);
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "TELE_NETWORK_FACILITY_REMOVED", "TeleFacility",
                f.getId(), null, "Removed from the telemedicine network: " + f.getHospitalName());
    }

    /** A hub sits above its spokes and the chain of hubs never loops back. */
    void validateParent(UUID hospitalId, FacilityLevel level, TeleFacility parent, UUID tenantId) {
        if (parent == null) {
            return;
        }
        if (parent.getHospitalId().equals(hospitalId)) {
            throw new BusinessRuleException("HUB_IS_SELF", "A facility cannot be its own hub.");
        }
        if (!parent.isActive() || !parent.isHub()) {
            throw new BusinessRuleException("PARENT_NOT_A_HUB", parent.getHospitalName() + " is not an active hub.");
        }
        if (level.rank() != 0 && parent.getFacilityLevel().rank() != 0 && parent.getFacilityLevel().rank() >= level.rank()) {
            throw new BusinessRuleException("HUB_LEVEL_TOO_LOW",
                    "The hub must be a higher-level facility than " + label(level) + ".");
        }
        Set<UUID> seen = new HashSet<>();
        seen.add(hospitalId);
        TeleFacility cursor = parent;
        while (cursor != null) {
            if (!seen.add(cursor.getHospitalId())) {
                throw new BusinessRuleException("HUB_CYCLE", "This would make the network loop back on itself.");
            }
            UUID next = cursor.getParentHospitalId();
            cursor = next == null ? null : facilities.findByTenantIdAndHospitalId(tenantId, next).orElse(null);
        }
    }

    static boolean defaultHub(FacilityLevel level) {
        return switch (level) {
            case STATE_HUB, MEDICAL_COLLEGE, DISTRICT_HOSPITAL -> true;
            default -> false;
        };
    }

    private static String label(FacilityLevel level) {
        return level.name().replace('_', ' ').toLowerCase();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
