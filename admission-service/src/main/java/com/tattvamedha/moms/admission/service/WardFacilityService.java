package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedReference;
import com.tattvamedha.moms.admission.dto.request.WardRequest;
import com.tattvamedha.moms.admission.dto.response.WardResponse;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.WardBed;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;
import com.tattvamedha.moms.admission.mapper.WardMapper;
import com.tattvamedha.moms.admission.repository.WardBedRepository;
import com.tattvamedha.moms.admission.repository.WardRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IPD wards from the facility hierarchy. hospital-service owns campuses, buildings, floors, wings, rooms and beds;
 * admission-service owns wards (nursing unit, tariff, bed charge). A ward set up from a wing takes that wing's beds;
 * one set up from a floor takes the floor's rooms that are not in any wing. One active ward per area.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WardFacilityService {

    private final WardRepository wards;
    private final WardBedRepository wardBeds;
    private final WardService wardService;
    private final WardMapper mapper;
    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    /** A wing (or floor) of hospital-service, as returned by its internal area endpoint. */
    public record AreaReference(String areaType, UUID areaId, String code, String name, UUID floorId, String floorName,
                                String buildingName, String campusName, boolean active) {
        String label() {
            return Stream.of(campusName, buildingName, floorName, "WING".equals(areaType) ? name : null)
                    .filter(Objects::nonNull).filter(s -> !s.isBlank()).collect(Collectors.joining(" › "));
        }
    }

    public record FromAreaRequest(
            @NotBlank(message = "Choose a wing or a floor") @Pattern(regexp = "WING|FLOOR", message = "Choose a wing or a floor") String areaType,
            @NotNull(message = "Choose the wing or floor") UUID areaId,
            @Size(max = 30, message = "Code must be at most 30 characters") String code,
            @Size(max = 150, message = "Name must be at most 150 characters") String name,
            @NotNull(message = "Ward type is required") WardType wardType,
            UUID departmentId,
            @NotBlank(message = "Tariff class is required") @Size(max = 30, message = "Tariff class must be at most 30 characters") String tariffClass,
            UUID bedChargeServiceId,
            @Size(max = 100, message = "Nursing station must be at most 100 characters") String nursingStation) {
    }

    public record SkippedBed(String bedNumber, String roomNumber, String reason) {
    }

    public record BedSync(WardResponse ward, int bedsAdded, List<SkippedBed> skipped) {
    }

    /** Ward per facility area, for the facility page ("Wing B = General Ward A, 12 beds"). */
    public record AreaWard(UUID wardId, String code, String name, String wardType, String status, String areaType, UUID areaId,
                           String areaLabel, long beds) {
    }

    @Transactional
    public BedSync createFromArea(FromAreaRequest r) {
        Scope scope = scopes.hospitalScope();
        AreaReference area = area(scope, r.areaType(), r.areaId());
        if (!area.active()) {
            throw new BusinessRuleException("AREA_INACTIVE", ("WING".equals(area.areaType()) ? "Wing " : "Floor ") + area.name()
                    + " is inactive in the facility hierarchy.");
        }
        wards.findAll(Specs.<Ward>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("areaId", area.areaId()),
                        Specs.eq("status", WardStatus.ACTIVE)))
                .stream().findFirst().ifPresent(w -> {
                    throw new DuplicateResourceException("AREA_ALREADY_A_WARD", ("WING".equals(area.areaType()) ? "Wing " : "Floor ")
                            + area.name() + " is already set up as ward " + w.getName() + " (" + w.getCode() + ").");
                });
        String code = blank(r.code()) ? defaultCode(area) : r.code().trim();
        String name = blank(r.name()) ? area.name() : r.name().trim();
        WardResponse created = wardService.create(new WardRequest(code, name, r.wardType(), r.departmentId(), r.tariffClass(),
                r.bedChargeServiceId(), r.nursingStation()));
        Ward ward = wards.findByIdAndTenantIdAndHospitalId(created.id(), scope.tenantId(), scope.hospitalId()).orElseThrow();
        ward.setAreaType(area.areaType());
        ward.setAreaId(area.areaId());
        ward.setAreaLabel(area.label());
        wards.saveAndFlush(ward);
        BedSync sync = addAreaBeds(scope, ward);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "WARD_CREATED_FROM_FACILITY", "Ward", ward.getId(),
                null, ward.getCode() + " from " + area.areaType().toLowerCase() + " " + area.name() + ", " + sync.bedsAdded() + " bed(s)");
        log.info("Ward created from facility area wardId={} areaType={} bedsAdded={}", ward.getId(), area.areaType(), sync.bedsAdded());
        return sync;
    }

    /** Adds beds created in the ward's wing / floor since the last sync (new rooms, new beds). */
    @Transactional
    public BedSync syncAreaBeds(UUID wardId) {
        Scope scope = scopes.hospitalScope();
        Ward ward = wards.findByIdAndTenantIdAndHospitalId(wardId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward"));
        if (ward.getAreaId() == null) {
            throw new BusinessRuleException("WARD_NOT_LINKED", "This ward was not set up from a wing or floor; add beds one by one from the bed board.");
        }
        if (ward.getStatus() != WardStatus.ACTIVE) {
            throw new BusinessRuleException("WARD_INACTIVE", "Ward " + ward.getName() + " is inactive.");
        }
        AreaReference area = area(scope, ward.getAreaType(), ward.getAreaId());
        ward.setAreaLabel(area.label());
        return addAreaBeds(scope, ward);
    }

    public List<AreaWard> areaWards() {
        Scope scope = scopes.hospitalScope();
        List<Ward> linked = wards.findAll(Specs.<Ward>all(Specs.hospital(scope.tenantId(), scope.hospitalId())))
                .stream().filter(w -> w.getAreaId() != null).toList();
        return linked.stream().map(w -> new AreaWard(w.getId(), w.getCode(), w.getName(), w.getWardType().name(), w.getStatus().name(),
                w.getAreaType(), w.getAreaId(), w.getAreaLabel(), wardBeds.findByWard_IdAndActiveTrueOrderByBedNumberAsc(w.getId()).size())).toList();
    }

    /** Is this physical bed inside the ward's area? Wards without an area accept any bed of the hospital. */
    public static boolean inArea(Ward ward, BedReference bed) {
        if (ward.getAreaId() == null) {
            return true;
        }
        return "WING".equals(ward.getAreaType()) ? ward.getAreaId().equals(bed.wingId())
                : ward.getAreaId().equals(bed.floorId()) && bed.wingId() == null;
    }

    private BedSync addAreaBeds(Scope scope, Ward ward) {
        List<BedReference> all = client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + scope.hospitalId() + "/beds",
                        null, null, new ParameterizedTypeReference<List<BedReference>>() { })
                .orElse(List.of());
        Map<UUID, WardBed> mapped = new HashMap<>();
        wardBeds.findAll(Specs.<WardBed>all(Specs.hospital(scope.tenantId(), scope.hospitalId()))).forEach(b -> mapped.put(b.getBedId(), b));
        int added = 0;
        List<SkippedBed> skipped = new ArrayList<>();
        for (BedReference bed : all) {
            if (!inArea(ward, bed)) {
                continue;
            }
            WardBed existing = mapped.get(bed.bedId());
            if (existing != null) {
                if (!existing.getWard().getId().equals(ward.getId())) {
                    skipped.add(new SkippedBed(bed.bedNumber(), bed.roomNumber(), existing.isActive()
                            ? "Already in ward " + existing.getWard().getName()
                            : "Removed from ward " + existing.getWard().getName() + " earlier"));
                }
                continue;
            }
            if (!bed.active()) {
                skipped.add(new SkippedBed(bed.bedNumber(), bed.roomNumber(), "Inactive in the facility hierarchy"));
                continue;
            }
            WardBed wb = new WardBed();
            wb.setTenantId(scope.tenantId());
            wb.setHospitalId(scope.hospitalId());
            wb.setWard(ward);
            wb.setBedId(bed.bedId());
            wb.setBedNumber(bed.bedNumber());
            wb.setRoomNumber(bed.roomNumber());
            wb.setRoomId(bed.roomId());
            wb.setRoomName(bed.roomName());
            wb.setBedType(bed.bedType());
            wb.setLocationPath(bed.locationPath());
            wb.setLocationSyncedAt(Instant.now());
            wb.setHousekeepingStatus(HousekeepingStatus.READY);
            wb.setActive(true);
            wardBeds.save(wb);
            added++;
        }
        wardBeds.flush();
        return new BedSync(mapper.toResponse(ward), added, skipped);
    }

    private AreaReference area(Scope scope, String areaType, UUID areaId) {
        String path = "/api/v1/internal/hospitals/" + scope.hospitalId() + "/areas/" + ("WING".equals(areaType) ? "wings" : "floors") + "/" + areaId;
        return client.getOptional("hospital-service", path, null, null, new ParameterizedTypeReference<AreaReference>() { })
                .orElseThrow(() -> new ResourceNotFoundException("AREA_NOT_FOUND", "That wing or floor does not exist in this hospital."));
    }

    private static String defaultCode(AreaReference area) {
        String c = (area.code() == null ? area.name() : area.code()).toUpperCase().replaceAll("[^A-Z0-9]+", "-").replaceAll("(^-|-$)", "");
        String code = ("WING".equals(area.areaType()) ? "W-" : "F-") + (c.isEmpty() ? "AREA" : c);
        return code.length() > 30 ? code.substring(0, 30) : code;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
