package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.AdmissionDtos.AddWardBedRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedReference;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedView;
import com.tattvamedha.moms.admission.dto.response.WardBedResponse;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.BedOccupancy;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.WardBed;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.mapper.WardBedMapper;
import com.tattvamedha.moms.admission.repository.AdmissionRepository;
import com.tattvamedha.moms.admission.repository.BedOccupancyRepository;
import com.tattvamedha.moms.admission.repository.WardBedRepository;
import com.tattvamedha.moms.admission.repository.WardRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ResourceUnavailableException;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Ward / bed board (Ward -> Room -> Available Bed) and housekeeping turnaround. */
@Slf4j
@Service
@RequiredArgsConstructor
public class BedManagementService {

    private final WardRepository wards;
    private final WardBedRepository wardBeds;
    private final BedOccupancyRepository occupancies;
    private final AdmissionRepository admissions;
    private final WardBedMapper mapper;
    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Transactional
    public WardBedResponse addBed(AddWardBedRequest r) {
        Scope scope = scopes.hospitalScope();
        Ward ward = activeWard(scope, r.wardId());
        BedReference bed = client.getOptional("hospital-service",
                        "/api/v1/internal/hospitals/" + scope.hospitalId() + "/beds/" + r.bedId(), null, null,
                        new ParameterizedTypeReference<BedReference>() { })
                .orElseThrow(() -> new ResourceNotFoundException("BED_NOT_FOUND", "The bed does not exist in this hospital."));
        if (!bed.active()) {
            throw new BusinessRuleException("BED_INACTIVE", "Bed " + bed.bedNumber() + " is inactive in the facility register.");
        }
        if (!WardFacilityService.inArea(ward, bed)) {
            throw new BusinessRuleException("BED_OUTSIDE_WARD_AREA", "Bed " + bed.bedNumber() + " (room " + bed.roomNumber()
                    + ") is not in " + ward.getAreaLabel() + ", the area of ward " + ward.getName() + ".");
        }
        WardBed wb = new WardBed();
        wb.setTenantId(scope.tenantId());
        wb.setHospitalId(scope.hospitalId());
        wb.setWard(ward);
        wb.setBedId(bed.bedId());
        wb.setBedNumber(bed.bedNumber());
        wb.setRoomNumber(bed.roomNumber());
        copyLocation(wb, bed);
        wb.setHousekeepingStatus(HousekeepingStatus.READY);
        wb.setActive(true);
        wardBeds.saveAndFlush(wb);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "WARD_BED_ADDED", "WardBed", wb.getId(),
                null, ward.getCode() + "/" + wb.getBedNumber());
        return mapper.toResponse(wb);
    }

    /** Board without a room filter (kept for callers that predate rooms). */
    @Transactional
    public List<BedView> board(UUID wardId, boolean onlyAvailable) {
        return board(wardId, null, onlyAvailable);
    }

    /**
     * Ward → Room → Bed board. With a ward only that ward's beds; with a room only that room's beds. Locations are
     * refreshed from the facility register at most every {@link #LOCATION_REFRESH} per hospital.
     */
    @Transactional
    public List<BedView> board(UUID wardId, UUID roomId, boolean onlyAvailable) {
        Scope scope = scopes.hospitalScope();
        refreshLocationsIfStale(scope);
        List<WardBed> beds = wardId != null
                ? wardBeds.findByWard_IdAndActiveTrueOrderByBedNumberAsc(activeWard(scope, wardId).getId())
                : wardBeds.findAll(Specs.<WardBed>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("active", true)));
        Set<UUID> occupied = new HashSet<>(occupancies.occupiedBedIds(scope.tenantId(), scope.hospitalId()));
        Map<UUID, Admission> byBed = new HashMap<>();
        admissions.findAll(Specs.<Admission>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("status", AdmissionStatus.ADMITTED)))
                .forEach(a -> { if (a.getCurrentBed() != null) byBed.put(a.getCurrentBed().getId(), a); });
        admissions.findAll(Specs.<Admission>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("status", AdmissionStatus.DISCHARGE_INITIATED)))
                .forEach(a -> { if (a.getCurrentBed() != null) byBed.put(a.getCurrentBed().getId(), a); });
        return beds.stream().map(b -> {
                    boolean occ = occupied.contains(b.getId());
                    Admission a = byBed.get(b.getId());
                    return new BedView(b.getId(), b.getBedId(), b.getBedNumber(), b.getRoomNumber(), b.getWard().getId(),
                            b.getWard().getName(), b.getHousekeepingStatus(), occ, a == null ? null : a.getId(),
                            a == null ? null : a.getPatientName(), !occ && b.getHousekeepingStatus() == HousekeepingStatus.READY,
                            b.getRoomId(), b.getRoomName(), b.getBedType(), b.getLocationPath(),
                            com.tattvamedha.moms.admission.dto.AdmissionDtos.location(b));
                })
                .filter(v -> roomId == null || roomId.equals(v.roomId()))
                .filter(v -> !onlyAvailable || v.allocatable())
                .toList();
    }

    @Transactional
    public WardBedResponse setHousekeeping(UUID wardBedId, HousekeepingStatus status) {
        Scope scope = scopes.hospitalScope();
        WardBed b = wardBeds.lockById(wardBedId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward bed"));
        if (occupancies.existsByWardBed_IdAndReleasedAtIsNull(b.getId()) && status != HousekeepingStatus.READY) {
            throw new InvalidStateTransitionException("An occupied bed cannot be taken out of service; transfer the patient first.");
        }
        b.setHousekeepingStatus(status);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "BED_HOUSEKEEPING_" + status, "WardBed",
                b.getId(), null, b.getBedNumber());
        return mapper.toResponse(b);
    }

    /**
     * Takes a bed out of a ward (soft delete) or puts it back. An occupied bed cannot be removed.
     * Optionally moves the bed to another active ward of the same hospital.
     */
    @Transactional
    public WardBedResponse setActive(UUID wardBedId, boolean active, UUID moveToWardId) {
        Scope scope = scopes.hospitalScope();
        WardBed b = wardBeds.lockById(wardBedId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward bed"));
        if (!active && occupancies.existsByWardBed_IdAndReleasedAtIsNull(b.getId())) {
            throw new InvalidStateTransitionException("An occupied bed cannot be removed; discharge or transfer the patient first.");
        }
        if (moveToWardId != null && !moveToWardId.equals(b.getWard().getId())) {
            if (occupancies.existsByWardBed_IdAndReleasedAtIsNull(b.getId())) {
                throw new InvalidStateTransitionException("An occupied bed cannot be moved to another ward.");
            }
            b.setWard(activeWard(scope, moveToWardId));
        }
        if (active && b.getWard().getStatus() != WardStatus.ACTIVE) {
            throw new InvalidStateTransitionException("The ward is not active.");
        }
        b.setActive(active);
        if (active) {
            b.setHousekeepingStatus(HousekeepingStatus.READY);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE,
                active ? "WARD_BED_ACTIVATED" : "WARD_BED_REMOVED", "WardBed", b.getId(), null,
                b.getWard().getCode() + "/" + b.getBedNumber());
        return mapper.toResponse(b);
    }

    /** Locks and validates a bed for allocation. */
    WardBed lockAllocatable(Scope scope, UUID wardBedId) {
        WardBed b = wardBeds.lockById(wardBedId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward bed"));
        if (!b.isActive() || b.getWard().getStatus() != WardStatus.ACTIVE) {
            throw new ResourceUnavailableException("BED_UNAVAILABLE", "Bed " + b.getBedNumber() + " is not in service.");
        }
        if (occupancies.existsByWardBed_IdAndReleasedAtIsNull(b.getId())) {
            throw new ResourceUnavailableException("BED_OCCUPIED", "This bed is already occupied.");
        }
        if (b.getHousekeepingStatus() != HousekeepingStatus.READY) {
            throw new ResourceUnavailableException("BED_NOT_READY",
                    "Bed " + b.getBedNumber() + " is " + b.getHousekeepingStatus().name().toLowerCase() + " and not ready for a patient.");
        }
        return b;
    }

    BedOccupancy occupy(Scope scope, Admission a, WardBed bed, String reason) {
        return occupy(scope, a, bed, reason, null);
    }

    /** Opens a bed period. {@code from} is the bed the patient left (transfers); the responsible staff member is kept. */
    BedOccupancy occupy(Scope scope, Admission a, WardBed bed, String reason, WardBed from) {
        BedOccupancy o = new BedOccupancy();
        o.setFromWardBed(from);
        if (scope.actor() != null) {
            o.setMovedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
            o.setMovedByName(com.tattvamedha.moms.common.security.ActorResolver.currentDisplayName());
        }
        o.setTenantId(scope.tenantId());
        o.setHospitalId(scope.hospitalId());
        o.setAdmission(a);
        o.setWardBed(bed);
        o.setOccupiedAt(java.time.Instant.now());
        o.setTransferReason(reason);
        occupancies.saveAndFlush(o); // flush: uk_bed_occupancy_live_bed is the final guard against races
        a.setCurrentBed(bed);
        a.setWard(bed.getWard());
        return o;
    }

    void release(Admission a, HousekeepingStatus next) {
        occupancies.findByAdmission_IdAndReleasedAtIsNull(a.getId()).ifPresent(o -> {
            o.setReleasedAt(java.time.Instant.now());
            o.getWardBed().setHousekeepingStatus(next);
        });
        occupancies.flush();
    }

    // ------------------------------------------------------------------ facility locations

    static final java.time.Duration LOCATION_REFRESH = java.time.Duration.ofMinutes(10);
    private final Map<UUID, java.time.Instant> lastRefresh = new java.util.concurrent.ConcurrentHashMap<>();

    private void refreshLocationsIfStale(Scope scope) {
        java.time.Instant last = lastRefresh.get(scope.hospitalId());
        if (last != null && last.plus(LOCATION_REFRESH).isAfter(java.time.Instant.now())) {
            return;
        }
        try {
            syncLocations(scope);
        } catch (RuntimeException ex) {
            // The facility register is unreachable: keep showing the last known locations.
            log.warn("Bed locations not refreshed hospitalId={} reason={}", scope.hospitalId(), ex.getMessage());
        }
    }

    /**
     * Copies room, bed type and the readable location of every mapped bed from the facility register, so renamed
     * rooms or floors show correctly. Returns the number of beds whose details changed.
     */
    @Transactional
    public int syncLocations(Scope scope) {
        List<BedReference> refs = client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + scope.hospitalId() + "/beds",
                        null, null, new ParameterizedTypeReference<List<BedReference>>() { })
                .orElse(List.of());
        lastRefresh.put(scope.hospitalId(), java.time.Instant.now());
        Map<UUID, BedReference> byBed = new HashMap<>();
        refs.forEach(r -> byBed.put(r.bedId(), r));
        int changed = 0;
        for (WardBed wb : wardBeds.findAll(Specs.<WardBed>all(Specs.hospital(scope.tenantId(), scope.hospitalId())))) {
            BedReference r = byBed.get(wb.getBedId());
            if (r == null) {
                continue;
            }
            String before = wb.getBedNumber() + "|" + wb.getRoomNumber() + "|" + wb.getRoomName() + "|" + wb.getBedType() + "|"
                    + wb.getLocationPath() + "|" + wb.getRoomId();
            wb.setBedNumber(r.bedNumber());
            wb.setRoomNumber(r.roomNumber());
            copyLocation(wb, r);
            String after = wb.getBedNumber() + "|" + wb.getRoomNumber() + "|" + wb.getRoomName() + "|" + wb.getBedType() + "|"
                    + wb.getLocationPath() + "|" + wb.getRoomId();
            if (!before.equals(after)) {
                changed++;
            }
        }
        return changed;
    }

    private static void copyLocation(WardBed wb, BedReference r) {
        wb.setRoomId(r.roomId());
        wb.setRoomName(r.roomName());
        wb.setBedType(r.bedType());
        wb.setLocationPath(r.locationPath());
        wb.setLocationSyncedAt(java.time.Instant.now());
    }

    private Ward activeWard(Scope scope, UUID wardId) {
        Ward w = wards.findByIdAndTenantIdAndHospitalId(wardId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward"));
        if (w.getStatus() != WardStatus.ACTIVE) {
            throw new BusinessRuleException("WARD_INACTIVE", "Ward " + w.getName() + " is inactive.");
        }
        return w;
    }
}
