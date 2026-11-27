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
                f.id, f.floorName, h.id, c.campusName, bl.buildingName, w.wingName)
            from Bed b join b.room r join r.floor f join f.building bl join bl.campus c join c.hospital h left join r.wing w
            where h.deleted = false""";

    public record HospitalScope(UUID hospitalId, UUID tenantId, String hospitalCode, String hospitalName, String status) {
    }

    /** Physical bed master data. Occupancy is owned by admission-service. */
    public record BedReference(UUID bedId, String bedNumber, String bedType, String masterStatus, String chargeCategory,
                               boolean active, UUID roomId, String roomNumber, String roomName, String roomType,
                               UUID departmentId, UUID floorId, String floorName, UUID hospitalId,
                               String campusName, String buildingName, String wingName) {
    }
}
