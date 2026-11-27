package com.tattvamedha.moms.hospital.controller;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.JwtActorResolver;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Names of hospitals for the header and hospital switcher of signed-in staff, who usually cannot read the hospital
 * list. Only the caller's own organisation is answered, only by id, and only the name, code and status are returned.
 * Which hospitals a user may work in is decided by auth-service (authorizedHospitals), not here.
 */
@RestController
@RequestMapping("/api/v1/hospitals")
public class HospitalNamesController {

    static final int MAX_IDS = 25;

    private final HospitalRepository hospitals;
    private final JwtActorResolver actors;

    public HospitalNamesController(HospitalRepository hospitals, JwtActorResolver actors) {
        this.hospitals = hospitals;
        this.actors = actors;
    }

    @GetMapping("/names")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public List<HospitalName> names(@RequestParam List<UUID> ids, Authentication authentication) {
        CurrentActor actor = actors.resolve(authentication);
        LinkedHashSet<UUID> wanted = new LinkedHashSet<>(ids == null ? List.of() : ids);
        wanted.remove(null);
        if (wanted.isEmpty()) {
            return List.of();
        }
        if (wanted.size() > MAX_IDS) {
            throw new com.tattvamedha.moms.hospital.exception.InvalidRequestException("Ask for at most " + MAX_IDS + " hospitals at a time.");
        }
        return hospitals.findAllById(wanted).stream()
                .filter(h -> !h.isDeleted())
                .filter(h -> actor.primeSuperAdmin() || Objects.equals(h.getTenantId(), actor.organizationId()))
                .sorted(Comparator.comparing(Hospital::getHospitalName, String.CASE_INSENSITIVE_ORDER))
                .map(h -> new HospitalName(h.getId(), h.getHospitalName(), h.getHospitalCode(), h.getStatus().name(), h.getLogoFileId()))
                .toList();
    }

    public record HospitalName(UUID id, String hospitalName, String hospitalCode, String status, UUID logoFileId) {
    }
}
