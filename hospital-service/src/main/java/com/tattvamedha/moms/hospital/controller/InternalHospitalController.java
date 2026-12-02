package com.tattvamedha.moms.hospital.controller;

import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal (service-token only) read endpoints. hospital-service is the system of record for which tenant owns a
 * hospital and for the physical bed inventory; other services use these to validate references.
 * The gateway does not route /api/v1/internal/**.
 */
@RestController
@RequestMapping("/api/v1/internal/hospitals")
public class InternalHospitalController {

    private final HospitalRepository hospitals;
    private final EntityManager em;

    public InternalHospitalController(HospitalRepository hospitals, EntityManager em) {
        this.hospitals = hospitals;
        this.em = em;
    }

    @GetMapping("/{hospitalId}/scope")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<HospitalScope> scope(@PathVariable UUID hospitalId) {
        return hospitals.findByIdAndDeletedFalse(hospitalId)
                .map(h -> ResponseEntity.ok(new HospitalScope(h.getId(), h.getTenantId(), h.getHospitalCode(),
                        h.getHospitalName(), h.getStatus().name())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Phase 23: what a clinical document prints in its header (name, address, contact, logo file). */
    @GetMapping("/{hospitalId}/document-header")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<DocumentHeader> documentHeader(@PathVariable UUID hospitalId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT h.id, h.hospital_name, h.legal_name, h.registration_number, h.logo_file_id, h.timezone,
                       a.address_line1, a.address_line2, a.city, a.state, a.postal_code, a.country,
                       c.mobile, c.email
                FROM hospitals h
                LEFT JOIN LATERAL (SELECT * FROM hospital_addresses x WHERE x.hospital_id = h.id AND x.active
                                   ORDER BY x.primary_address DESC, x.id LIMIT 1) a ON TRUE
                LEFT JOIN LATERAL (SELECT * FROM hospital_contacts y WHERE y.hospital_id = h.id AND y.active
                                   ORDER BY y.primary_contact DESC, y.id LIMIT 1) c ON TRUE
                WHERE h.id = :id AND h.deleted = FALSE""").setParameter("id", hospitalId).getResultList();
        if (rows.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Object[] r = rows.get(0);
        return ResponseEntity.ok(new DocumentHeader((UUID) r[0], (String) r[1], (String) r[2], (String) r[3], (UUID) r[4],
                (String) r[5], (String) r[6], (String) r[7], (String) r[8], (String) r[9], (String) r[10], (String) r[11], (String) r[12],
                (String) r[13]));
    }

    public record DocumentHeader(UUID hospitalId, String hospitalName, String legalName, String registrationNumber, UUID logoFileId,
                                 String timezone, String addressLine1, String addressLine2, String city, String state, String postalCode,
                                 String country, String phone, String email) {
    }

    @GetMapping("/{hospitalId}/beds")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public List<BedReference> beds(@PathVariable UUID hospitalId) {
        return em.createQuery(BED_QUERY + " and h.id = :hospitalId order by r.roomNumber, b.bedNumber", BedReference.class)
                .setParameter("hospitalId", hospitalId)
                .getResultList();
    }

    @GetMapping("/{hospitalId}/beds/{bedId}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<BedReference> bed(@PathVariable UUID hospitalId, @PathVariable UUID bedId) {
        return em.createQuery(BED_QUERY + " and h.id = :hospitalId and b.id = :bedId", BedReference.class)
                .setParameter("hospitalId", hospitalId)
                .setParameter("bedId", bedId)
                .getResultStream().findFirst()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static final String BED_QUERY = """
            select new com.tattvamedha.moms.hospital.controller.InternalHospitalController$BedReference(
                b.id, b.bedNumber, b.bedType, cast(b.status as string), b.chargeCategory, b.active,
                r.id, r.roomNumber, r.roomName, cast(r.roomType as string), r.departmentId,
                f.id, f.floorName, h.id, c.campusName, bl.buildingName, w.wingName, w.id)
            from Bed b join b.room r join r.floor f join f.building bl join bl.campus c join c.hospital h left join r.wing w
            where h.deleted = false""";

    public record HospitalScope(UUID hospitalId, UUID tenantId, String hospitalCode, String hospitalName, String status) {
    }

    /** Physical bed master data. Occupancy is owned by admission-service. */
    public record BedReference(UUID bedId, String bedNumber, String bedType, String masterStatus, String chargeCategory,
                               boolean active, UUID roomId, String roomNumber, String roomName, String roomType,
                               UUID departmentId, UUID floorId, String floorName, UUID hospitalId,
                               String campusName, String buildingName, String wingName, UUID wingId) {
    }

    /**
     * A wing (or a floor) that admission-service turns into an IPD ward: its readable location, so the ward shows
     * where it is. Wings and floors are owned here; wards are owned by admission-service.
     */
    @GetMapping("/{hospitalId}/areas/{areaType}/{areaId}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<AreaReference> area(@PathVariable UUID hospitalId, @PathVariable String areaType, @PathVariable UUID areaId) {
        String jpql = switch (areaType) {
            case "wings" -> """
                    select new com.tattvamedha.moms.hospital.controller.InternalHospitalController$AreaReference(
                        'WING', w.id, w.wingCode, w.wingName, f.id, f.floorName, bl.buildingName, c.campusName,
                        (w.active and f.active and bl.active and c.active))
                    from Wing w join w.floor f join f.building bl join bl.campus c join c.hospital h
                    where h.deleted = false and h.id = :hospitalId and w.id = :areaId""";
            case "floors" -> """
                    select new com.tattvamedha.moms.hospital.controller.InternalHospitalController$AreaReference(
                        'FLOOR', f.id, f.floorCode, f.floorName, f.id, f.floorName, bl.buildingName, c.campusName,
                        (f.active and bl.active and c.active))
                    from Floor f join f.building bl join bl.campus c join c.hospital h
                    where h.deleted = false and h.id = :hospitalId and f.id = :areaId""";
            default -> null;
        };
        if (jpql == null) {
            return ResponseEntity.notFound().build();
        }
        return em.createQuery(jpql, AreaReference.class).setParameter("hospitalId", hospitalId).setParameter("areaId", areaId)
                .getResultStream().findFirst().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    public record AreaReference(String areaType, UUID areaId, String code, String name, UUID floorId, String floorName,
                                String buildingName, String campusName, boolean active) {
    }
}
