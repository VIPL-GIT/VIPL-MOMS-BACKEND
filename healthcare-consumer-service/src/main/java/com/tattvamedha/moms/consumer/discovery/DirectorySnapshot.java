package com.tattvamedha.moms.consumer.discovery;

import com.tattvamedha.moms.common.exception.ExternalServiceException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A short-lived, read-only copy of everything that is published (facilities, departments, doctors, services). Public
 * searches read this copy instead of calling every owner on every keystroke. A publication change shows up within the
 * TTL; if the owners cannot be reached, the last good copy keeps serving (and the failure is logged).
 */
@Component
public class DirectorySnapshot {

    private static final Logger log = LoggerFactory.getLogger(DirectorySnapshot.class);

    public record ImageRef(String category, UUID ownerId) {
    }

    /** One immutable copy. Lists are per hospital; doctors keep only their published facilities. */
    public record Directory(List<Map<String, Object>> facilities, Map<UUID, Map<String, Object>> facilityById,
                            Map<UUID, List<Map<String, Object>>> departments, Map<UUID, List<Map<String, Object>>> doctors,
                            Map<UUID, List<Map<String, Object>>> services, Map<UUID, Map<String, Object>> doctorById,
                            Map<UUID, ImageRef> images, Instant loadedAt) {
    }

    private final DiscoverySources sources;
    private final Duration ttl;
    private volatile Directory current;

    public DirectorySnapshot(DiscoverySources sources, @Value("${moms.discovery.snapshot-ttl:PT60S}") Duration ttl) {
        this.sources = sources;
        this.ttl = ttl;
    }

    public Directory get() {
        Directory d = current;
        if (d != null && d.loadedAt().plus(ttl).isAfter(Instant.now())) return d;
        synchronized (this) {
            d = current;
            if (d != null && d.loadedAt().plus(ttl).isAfter(Instant.now())) return d;
            try {
                current = load();
            } catch (RuntimeException ex) {
                if (d == null) {
                    log.error("Public directory could not be loaded: {}", ex.getMessage());
                    throw new ExternalServiceException("Hospital search is temporarily unavailable. Please try again shortly.");
                }
                log.warn("Public directory refresh failed, serving the copy from {}: {}", d.loadedAt(), ex.getMessage());
                current = new Directory(d.facilities(), d.facilityById(), d.departments(), d.doctors(), d.services(), d.doctorById(),
                        d.images(), Instant.now().minus(ttl).plusSeconds(15)); // retry in ~15 s
            }
            return current;
        }
    }

    /** Drops the copy (tests, and after an administrator changes publication through this service). */
    public void invalidate() {
        current = null;
    }

    @SuppressWarnings("unchecked")
    private Directory load() {
        List<Map<String, Object>> facilities = sources.facilities();
        Map<UUID, Map<String, Object>> byId = new LinkedHashMap<>();
        Map<UUID, ImageRef> images = new HashMap<>();
        for (Map<String, Object> f : facilities) {
            UUID id = uuid(f.get("hospitalId"));
            byId.put(id, f);
            UUID logo = uuid(f.get("logoFileId"));
            if (logo != null) images.put(logo, new ImageRef("HOSPITAL_LOGO", id));
        }
        Set<UUID> all = byId.keySet();
        Set<UUID> withDepartments = filter(byId, "publishDepartments");
        Set<UUID> withDoctors = filter(byId, "publishDoctors");
        Set<UUID> withServices = filter(byId, "publishServices");

        Map<UUID, List<Map<String, Object>>> departments = new HashMap<>();
        Map<UUID, Map<String, Object>> departmentById = new HashMap<>();
        for (Map<String, Object> d : sources.departments(withDepartments)) {
            UUID h = uuid(d.get("hospitalId"));
            if (!withDepartments.contains(h)) continue;
            departments.computeIfAbsent(h, k -> new ArrayList<>()).add(d);
            departmentById.put(uuid(d.get("departmentId")), d);
            UUID img = uuid(d.get("imageFileId"));
            if (img != null) images.put(img, new ImageRef("DEPARTMENT_IMAGE", uuid(d.get("departmentId"))));
        }

        Map<UUID, List<Map<String, Object>>> doctors = new HashMap<>();
        Map<UUID, Map<String, Object>> doctorById = new LinkedHashMap<>();
        for (Map<String, Object> raw : sources.doctors(withDoctors)) {
            Map<String, Object> doc = new LinkedHashMap<>(raw);
            List<Map<String, Object>> hospitals = ((List<Map<String, Object>>) raw.getOrDefault("hospitals", List.of())).stream()
                    .filter(h -> withDoctors.contains(uuid(h.get("hospitalId")))).toList();
            if (hospitals.isEmpty()) continue;
            // Only the facilities and departments that are themselves published.
            doc.put("hospitals", hospitals);
            doc.put("departments", ((List<Map<String, Object>>) raw.getOrDefault("departments", List.of())).stream()
                    .filter(dep -> departmentById.containsKey(uuid(dep.get("departmentId")))).toList());
            UUID id = uuid(doc.get("staffId"));
            doctorById.put(id, doc);
            for (Map<String, Object> h : hospitals) doctors.computeIfAbsent(uuid(h.get("hospitalId")), k -> new ArrayList<>()).add(doc);
            UUID photo = uuid(doc.get("photoFileId"));
            if (photo != null) images.put(photo, new ImageRef("STAFF_PHOTO", id));
        }

        Map<UUID, List<Map<String, Object>>> services = sources.services(withServices).stream()
                .filter(s -> withServices.contains(uuid(s.get("hospitalId"))))
                .collect(Collectors.groupingBy(s -> uuid(s.get("hospitalId"))));
        log.info("Public directory loaded facilities={} doctors={} departments={} services={}", all.size(), doctorById.size(),
                departmentById.size(), services.values().stream().mapToInt(List::size).sum());
        return new Directory(List.copyOf(facilities), Map.copyOf(byId), Map.copyOf(departments), Map.copyOf(doctors), Map.copyOf(services),
                java.util.Collections.unmodifiableMap(doctorById), Map.copyOf(images), Instant.now());
    }

    private static Set<UUID> filter(Map<UUID, Map<String, Object>> byId, String flag) {
        return byId.entrySet().stream().filter(e -> Boolean.TRUE.equals(e.getValue().get(flag))).map(Map.Entry::getKey)
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    static UUID uuid(Object o) {
        if (o == null) return null;
        if (o instanceof UUID u) return u;
        String s = Objects.toString(o, "");
        return s.isEmpty() ? null : UUID.fromString(s);
    }
}
