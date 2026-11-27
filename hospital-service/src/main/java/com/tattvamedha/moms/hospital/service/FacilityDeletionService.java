package com.tattvamedha.moms.hospital.service;

import com.tattvamedha.moms.hospital.entity.Bed;
import com.tattvamedha.moms.hospital.entity.Building;
import com.tattvamedha.moms.hospital.entity.Campus;
import com.tattvamedha.moms.hospital.entity.Floor;
import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.entity.Room;
import com.tattvamedha.moms.hospital.entity.ServiceLocation;
import com.tattvamedha.moms.hospital.entity.Wing;
import com.tattvamedha.moms.hospital.entity.enums.BedStatus;
import com.tattvamedha.moms.hospital.exception.ConflictException;
import com.tattvamedha.moms.hospital.exception.ResourceNotFoundException;
import com.tattvamedha.moms.hospital.integration.reference.FacilityReferenceClient;
import com.tattvamedha.moms.hospital.repository.BedRepository;
import com.tattvamedha.moms.hospital.repository.BuildingRepository;
import com.tattvamedha.moms.hospital.repository.CampusRepository;
import com.tattvamedha.moms.hospital.repository.FloorRepository;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.repository.RoomRepository;
import com.tattvamedha.moms.hospital.repository.ServiceLocationRepository;
import com.tattvamedha.moms.hospital.repository.WingRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Permanent (physical) deletion of facility records that were created by mistake and never used.
 *
 * <p>Rules, checked in this order, every one inside the same transaction and under a row lock:</p>
 * <ol>
 *   <li>the caller may manage this hospital's internal structure;</li>
 *   <li>the record is <em>inactive</em> — deactivating first stops other services creating new references
 *       (admission-service refuses inactive beds), which closes the race between the check and the delete;</li>
 *   <li>it has no child records at all, active or not (children must be deleted first, never cascaded);</li>
 *   <li>no other service still references it (admission ward-bed mappings, department location mappings);
 *       if a service cannot answer, deletion is refused.</li>
 * </ol>
 * The audit log keeps a {@code *_DELETED} entry; audit rows have no foreign key to the deleted record.
 */
@Service
public class FacilityDeletionService {

    private static final Logger log = LoggerFactory.getLogger(FacilityDeletionService.class);

    private final HospitalRepository hospitals;
    private final CampusRepository campuses;
    private final BuildingRepository buildings;
    private final FloorRepository floors;
    private final WingRepository wings;
    private final RoomRepository rooms;
    private final BedRepository beds;
    private final ServiceLocationRepository locations;
    private final HospitalAccessGuard guard;
    private final HospitalAuditService audit;
    private final FacilityReferenceClient references;

    public FacilityDeletionService(HospitalRepository hospitals, CampusRepository campuses, BuildingRepository buildings,
                                   FloorRepository floors, WingRepository wings, RoomRepository rooms, BedRepository beds,
                                   ServiceLocationRepository locations, HospitalAccessGuard guard,
                                   HospitalAuditService audit, FacilityReferenceClient references) {
        this.hospitals = hospitals;
        this.campuses = campuses;
        this.buildings = buildings;
        this.floors = floors;
        this.wings = wings;
        this.rooms = rooms;
        this.beds = beds;
        this.locations = locations;
        this.guard = guard;
        this.audit = audit;
        this.references = references;
    }

    @Transactional
    public void deleteCampus(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "campus", id);
        Campus campus = campuses.lockById(id)
                .filter(c -> c.getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Campus"));
        requireInactive("campus", campus.isActive(), id);
        blockIf(buildings.countByCampusId(id) > 0, "CAMPUS_HAS_BUILDINGS", id,
                "This campus cannot be deleted because it contains buildings. Delete its unused buildings first.");
        campuses.delete(campus);
        campuses.flush();
        recorded(hospital, actor, "CAMPUS_DELETED", "Campus", id, campus.getCampusCode());
    }

    @Transactional
    public void deleteBuilding(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "building", id);
        Building building = buildings.lockById(id)
                .filter(b -> b.getCampus().getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Building"));
        requireInactive("building", building.isActive(), id);
        blockIf(floors.countByBuildingId(id) > 0, "BUILDING_HAS_FLOORS", id,
                "This building cannot be deleted because it contains floors. Delete its unused floors first.");
        buildings.delete(building);
        buildings.flush();
        recorded(hospital, actor, "BUILDING_DELETED", "Building", id, building.getBuildingCode());
    }

    @Transactional
    public void deleteFloor(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "floor", id);
        Floor floor = floors.lockById(id)
                .filter(f -> f.getBuilding().getCampus().getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Floor"));
        requireInactive("floor", floor.isActive(), id);
        blockIf(rooms.countByFloorId(id) > 0, "FLOOR_HAS_ROOMS", id,
                "This floor cannot be deleted because it contains rooms. Delete its unused rooms first.");
        blockIf(wings.countByFloorId(id) > 0, "FLOOR_HAS_WINGS", id,
                "This floor cannot be deleted because it contains wings. Delete its unused wings first.");
        floors.delete(floor);
        floors.flush();
        recorded(hospital, actor, "FLOOR_DELETED", "Floor", id, floor.getFloorCode());
    }

    @Transactional
    public void deleteWing(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "wing", id);
        Wing wing = wings.lockById(id)
                .filter(w -> w.getFloor().getBuilding().getCampus().getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Wing"));
        requireInactive("wing", wing.isActive(), id);
        blockIf(rooms.countByWingId(id) > 0, "WING_HAS_ROOMS", id,
                "This wing cannot be deleted because rooms are assigned to it. Move or delete those rooms first.");
        wings.delete(wing);
        wings.flush();
        recorded(hospital, actor, "WING_DELETED", "Wing", id, wing.getWingCode());
    }

    @Transactional
    public void deleteRoom(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "room", id);
        Room room = rooms.lockById(id)
                .filter(r -> r.getFloor().getBuilding().getCampus().getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Room"));
        requireInactive("room", room.isActive(), id);
        blockIf(beds.countByRoomId(id) > 0, "ROOM_HAS_BEDS", id,
                "This room cannot be deleted because it contains beds. Remove eligible unused beds first.");
        blockIf(locations.countByRoomId(id) > 0, "ROOM_HAS_SERVICE_LOCATIONS", id,
                "This room cannot be deleted because service locations use it. Delete or move those service locations first.");
        rooms.delete(room);
        rooms.flush();
        recorded(hospital, actor, "ROOM_DELETED", "Room", id, room.getRoomNumber());
    }

    @Transactional
    public void deleteBed(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "bed", id);
        Bed bed = beds.lockById(id)
                .filter(b -> b.getRoom().getFloor().getBuilding().getCampus().getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Bed"));
        blockIf(bed.getStatus() == BedStatus.OCCUPIED || bed.getStatus() == BedStatus.RESERVED, "BED_OCCUPIED", id,
                "This bed is currently occupied or reserved and cannot be deleted.");
        requireInactive("bed", bed.isActive(), id);
        long used = references.admissionBedReferences(hospital.getTenantId(), hospitalId, id);
        blockIf(used > 0, "BED_HAS_ADMISSION_HISTORY", id,
                "This bed cannot be deleted because it is mapped to a ward and may have admission history. "
                        + "Keep it deactivated instead.");
        beds.delete(bed);
        beds.flush();
        recorded(hospital, actor, "BED_DELETED", "Bed", id, bed.getBedNumber());
    }

    @Transactional
    public void deleteLocation(UUID hospitalId, UUID id, CurrentActor actor) {
        Hospital hospital = manage(hospitalId, actor, "service location", id);
        ServiceLocation location = locations.lockById(id)
                .filter(l -> l.getHospital().getId().equals(hospitalId))
                .orElseThrow(() -> notFound("Service location"));
        requireInactive("service location", location.isActive(), id);
        long used = references.departmentLocationReferences(hospital.getTenantId(), hospitalId, id);
        blockIf(used > 0, "SERVICE_LOCATION_IN_USE", id,
                "This service location cannot be deleted because departments are mapped to it. Remove those mappings first.");
        locations.delete(location);
        locations.flush();
        recorded(hospital, actor, "SERVICE_LOCATION_DELETED", "ServiceLocation", id, location.getLocationCode());
    }

    // ------------------------------------------------------------------ helpers

    private Hospital manage(UUID hospitalId, CurrentActor actor, String type, UUID id) {
        log.info("Permanent deletion requested type={} id={} hospitalId={} actorId={}", type, id, hospitalId, actor.userId());
        Hospital hospital = hospitals.findByIdAndDeletedFalse(hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        guard.requireHospitalRead(actor, hospital);
        guard.requireInternalManagement(actor, hospital);
        return hospital;
    }

    private static ResourceNotFoundException notFound(String label) {
        return new ResourceNotFoundException(label + " not found. It may already have been deleted.");
    }

    private static void requireInactive(String label, boolean active, UUID id) {
        if (active) {
            log.warn("Permanent deletion blocked: record is active type={} id={}", label, id);
            throw new ConflictException("DEACTIVATE_BEFORE_DELETE",
                    "Deactivate this " + label + " before deleting it permanently.");
        }
    }

    private static void blockIf(boolean blocked, String code, UUID id, String message) {
        if (blocked) {
            log.warn("Permanent deletion blocked by dependencies code={} id={}", code, id);
            throw new ConflictException(code, message);
        }
    }

    private void recorded(Hospital hospital, CurrentActor actor, String action, String type, UUID id, String label) {
        audit.record(hospital, actor.userId(), action, type, id, label);
        // Report success only once the row removal has actually committed.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.info("Permanently deleted type={} id={} hospitalId={} actorId={}", type, id, hospital.getId(), actor.userId());
            }
        });
    }
}
