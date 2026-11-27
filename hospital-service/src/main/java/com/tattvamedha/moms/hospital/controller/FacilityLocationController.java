package com.tattvamedha.moms.hospital.controller;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.exception.ResourceNotFoundException;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import com.tattvamedha.moms.hospital.security.JwtActorResolver;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rooms that can be chosen for a job (OPD consultation, imaging, sample collection, procedures), with a readable
 * location built from the real facility hierarchy (campus › building › floor › wing › room). Only active rooms of
 * active parents are offered, and only rooms of the requested hospital.
 *
 * <p>A room is suitable for a use when its room type matches, or when a service location of that type is mapped to
 * it (Hospital → Facilities → Service locations). {@code maximumOccupancy} greater than 1 marks a room that several
 * clinicians may use at the same time; otherwise it is exclusive.
 */
@RestController
public class FacilityLocationController {

    /** Room types and service-location types that make a room suitable for each use. */
    private static final Map<String, Set<String>> ROOM_TYPES = Map.of(
            "CONSULTATION", Set.of("CONSULTATION"),
            "RADIOLOGY", Set.of("RADIOLOGY"),
            "LAB", Set.of("LAB"),
            "PROCEDURE", Set.of("OT"),
            "EMERGENCY", Set.of("EMERGENCY"));
    private static final Map<String, Set<String>> LOCATION_TYPES = Map.of(
            "CONSULTATION", Set.of("OPD"),
            "RADIOLOGY", Set.of("RADIOLOGY"),
            "LAB", Set.of("LAB_COLLECTION"),
            "PROCEDURE", Set.of(),
            "EMERGENCY", Set.of("EMERGENCY"));

    private final EntityManager em;
    private final HospitalRepository hospitals;
    private final HospitalAccessGuard guard;
    private final JwtActorResolver actors;

    public FacilityLocationController(EntityManager em, HospitalRepository hospitals, HospitalAccessGuard guard, JwtActorResolver actors) {
        this.em = em;
        this.hospitals = hospitals;
        this.guard = guard;
        this.actors = actors;
    }

    /** One selectable room with its readable location. */
    public record LocationOption(UUID roomId, String roomNumber, String roomName, String roomType, String status,
                                 UUID departmentId, Integer maximumOccupancy, boolean shared,
                                 UUID campusId, String campusName, UUID buildingId, String buildingName,
                                 UUID floorId, String floorName, UUID wingId, String wingName,
                                 String serviceLocationName, String serviceLocationType, String label, boolean active) {
    }

    /**
     * Rooms of this hospital suitable for {@code usage} (CONSULTATION, RADIOLOGY, LAB, PROCEDURE, EMERGENCY or ANY).
     * With a department, rooms of that department and rooms not tied to any department are returned.
     */
    @GetMapping("/api/v1/hospitals/{hospitalId}/facilities/locations")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public List<LocationOption> locations(@PathVariable UUID hospitalId,
                                          @RequestParam(defaultValue = "ANY") String usage,
                                          @RequestParam(required = false) UUID departmentId,
                                          Authentication auth) {
        Hospital h = hospitals.findByIdAndDeletedFalse(hospitalId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        guard.requireHospitalRead(actors.resolve(auth), h);
        String use = usage == null ? "ANY" : usage.trim().toUpperCase(Locale.ROOT);
        return query(hospitalId, null).stream()
                .filter(LocationOption::active)
                .filter(o -> !"MAINTENANCE".equals(o.status()) && !"INACTIVE".equals(o.status()))
                .filter(o -> suitable(o, use))
                .filter(o -> departmentId == null || o.departmentId() == null || departmentId.equals(o.departmentId()))
                .toList();
    }

    /** One room with its readable location, for other services (schedules, imaging, admissions). */
    @GetMapping("/api/v1/internal/hospitals/{hospitalId}/rooms/{roomId}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<LocationOption> room(@PathVariable UUID hospitalId, @PathVariable UUID roomId) {
        return query(hospitalId, roomId).stream().findFirst().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    static boolean suitable(LocationOption o, String use) {
        if ("ANY".equals(use)) {
            return true;
        }
        Set<String> types = ROOM_TYPES.get(use);
        if (types == null) {
            return false;
        }
        return types.contains(o.roomType())
                || (o.serviceLocationType() != null && LOCATION_TYPES.getOrDefault(use, Set.of()).contains(o.serviceLocationType()));
    }

    private List<LocationOption> query(UUID hospitalId, UUID roomId) {
        String jpql = """
                select r.id, r.roomNumber, r.roomName, cast(r.roomType as string), cast(r.status as string), r.departmentId,
                       r.maximumOccupancy, c.id, c.campusName, b.id, b.buildingName, f.id, f.floorName, w.id, w.wingName,
                       (r.active and f.active and b.active and c.active and (w is null or w.active))
                from Room r join r.floor f join f.building b join b.campus c join c.hospital h left join r.wing w
                where h.id = :hospitalId and h.deleted = false""" + (roomId == null ? "" : " and r.id = :roomId")
                + " order by c.campusName, b.buildingName, f.floorName, r.roomNumber";
        var q = em.createQuery(jpql, Object[].class).setParameter("hospitalId", hospitalId);
        if (roomId != null) {
            q.setParameter("roomId", roomId);
        }
        List<Object[]> rows = q.getResultList();
        Map<UUID, Object[]> serviceByRoom = new LinkedHashMap<>();
        em.createQuery("""
                        select s.room.id, s.locationName, cast(s.locationType as string) from ServiceLocation s
                        where s.hospital.id = :hospitalId and s.active = true and s.room is not null""", Object[].class)
                .setParameter("hospitalId", hospitalId).getResultList()
                .forEach(s -> serviceByRoom.putIfAbsent((UUID) s[0], s));
        List<LocationOption> out = new ArrayList<>();
        for (Object[] r : rows) {
            UUID id = (UUID) r[0];
            Object[] sl = serviceByRoom.get(id);
            String roomNumber = (String) r[1];
            String roomName = (String) r[2];
            Integer max = (Integer) r[6];
            String room = "Room " + roomNumber + (roomName == null || roomName.isBlank() ? "" : " · " + roomName);
            List<String> parts = new ArrayList<>(List.of((String) r[8], (String) r[10], (String) r[12]));
            if (r[14] != null) {
                parts.add((String) r[14]);
            }
            parts.add(room);
            String label = String.join(" › ", parts);
            String serviceName = sl == null ? null : (String) sl[1];
            if (serviceName != null) {
                label = label + " (" + serviceName + ")";
            }
            out.add(new LocationOption(id, roomNumber, roomName, (String) r[3], (String) r[4], (UUID) r[5], max,
                    max != null && max > 1, (UUID) r[7], (String) r[8], (UUID) r[9], (String) r[10], (UUID) r[11],
                    (String) r[12], (UUID) r[13], (String) r[14], serviceName, sl == null ? null : (String) sl[2], label,
                    Boolean.TRUE.equals(r[15])));
        }
        return out;
    }
}
