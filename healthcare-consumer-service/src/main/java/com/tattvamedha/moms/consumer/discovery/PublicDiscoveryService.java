package com.tattvamedha.moms.consumer.discovery;

import static com.tattvamedha.moms.consumer.discovery.DirectorySnapshot.uuid;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.consumer.discovery.DirectorySnapshot.Directory;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Public healthcare discovery: search, hospital and doctor pages and free slots, built only from what hospitals have
 * published. Every response is a fresh map of public fields (never an owner's object passed through), and nothing
 * here is invented: counts are real counts, and no ratings or reviews exist.
 */
@Service
public class PublicDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(PublicDiscoveryService.class);
    static final String IMAGE_PATH = "/api/v1/public/discovery/images/";
    private static final int MAX_DAYS_AHEAD = 60;

    private final DirectorySnapshot snapshot;
    private final DiscoverySources sources;
    private final int maxResults;

    public PublicDiscoveryService(DirectorySnapshot snapshot, DiscoverySources sources, @Value("${moms.discovery.max-results:50}") int maxResults) {
        this.snapshot = snapshot;
        this.sources = sources;
        this.maxResults = Math.max(5, Math.min(100, maxResults));
    }

    public record SearchQuery(String q, Double lat, Double lng, String city, Double radiusKm, String type, String specialty,
                              Boolean emergency, Boolean onlineBooking, Boolean openNow, String sort, Integer size) {
    }

    // ================================================================================================ search

    /**
     * Scale update (6 Dec 2026): the same public search is asked many times ("cardiology hyderabad", the home page's
     * empty search, each keystroke of a suggestion). Results are kept per directory copy, so a repeat costs one map
     * lookup and a new copy (at most a minute later) starts afresh. "Open now" depends on the clock and is never kept.
     */
    private final Map<Object, Object> answers = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Object, Object> eldest) {
            return size() > 2_000;
        }
    });

    private record CachedAnswer(java.time.Instant copy, String kind, Object query) {
    }

    @SuppressWarnings("unchecked")
    private <T> T remembered(String kind, Object query, java.util.function.Function<Directory, T> compute) {
        Directory dir = snapshot.get();
        CachedAnswer key = new CachedAnswer(dir.loadedAt(), kind, query);
        Object hit = answers.get(key);
        if (hit != null) return (T) hit;
        T value = compute.apply(dir);
        answers.put(key, value);
        return value;
    }

    public Map<String, Object> search(SearchQuery query) {
        if (Boolean.TRUE.equals(query.openNow())) return search(snapshot.get(), query);
        return remembered("search", query, dir -> search(dir, query));
    }

    private Map<String, Object> search(Directory dir, SearchQuery query) {
        String q = clean(query.q());
        List<String> tokens = tokens(q);
        int size = query.size() == null ? 20 : Math.max(1, Math.min(maxResults, query.size()));
        boolean near = query.lat() != null && query.lng() != null;
        if (near && (Math.abs(query.lat()) > 90 || Math.abs(query.lng()) > 180)) {
            throw new BusinessRuleException("LOCATION_INVALID", "The location is not valid.");
        }
        if (query.radiusKm() != null && (query.radiusKm() <= 0 || query.radiusKm() > 500)) {
            throw new BusinessRuleException("RADIUS_INVALID", "Choose a distance between 1 and 500 km.");
        }

        List<Map<String, Object>> hospitals = new ArrayList<>();
        for (Map<String, Object> f : dir.facilities()) {
            if (!passesFilters(dir, f, query)) continue;
            Double distance = near ? distanceKm(query.lat(), query.lng(), f) : null;
            if (query.radiusKm() != null && near && (distance == null || distance > query.radiusKm())) continue;
            int score = tokens.isEmpty() ? 1 : hospitalScore(dir, f, tokens);
            if (score <= 0) continue;
            Map<String, Object> card = hospitalCard(dir, f);
            card.put("distanceKm", distance == null ? null : Math.round(distance * 10) / 10.0);
            card.put("_score", score);
            card.put("matchedOn", matchedOn(dir, f, tokens));
            hospitals.add(card);
        }
        hospitals.sort(order(query.sort(), near));
        int hospitalTotal = hospitals.size();
        hospitals = new ArrayList<>(hospitals.subList(0, Math.min(size, hospitals.size())));
        hospitals.forEach(h -> h.remove("_score"));

        Set<UUID> allowedHospitals = dir.facilities().stream().filter(f -> passesFilters(dir, f, query))
                .map(f -> uuid(f.get("hospitalId"))).collect(Collectors.toSet());
        List<Map<String, Object>> doctors = new ArrayList<>();
        if (!tokens.isEmpty() || query.specialty() != null) {
            for (Map<String, Object> d : dir.doctorById().values()) {
                List<UUID> at = doctorHospitals(d).stream().filter(allowedHospitals::contains).toList();
                if (at.isEmpty()) continue;
                // "Dr Asha Hyderabad", "Dr Asha Medispring": words may also name where the doctor consults.
                String places = at.stream().map(h -> dir.facilityById().get(h)).filter(Objects::nonNull)
                        .map(f -> String.join(" ", str(f.get("name")), str(f.get("branchName")), str(f.get("locality")), str(f.get("city")),
                                str(f.get("district")), str(f.get("postalCode"))))
                        .collect(Collectors.joining(" ")).toLowerCase(Locale.ROOT);
                int score = doctorScore(d, tokens, query.specialty(), places);
                if (score <= 0) continue;
                Double nearest = null;
                if (near) {
                    for (UUID h : at) {
                        Double km = distanceKm(query.lat(), query.lng(), dir.facilityById().get(h));
                        if (km != null && (nearest == null || km < nearest)) nearest = km;
                    }
                    if (query.radiusKm() != null && (nearest == null || nearest > query.radiusKm())) continue;
                }
                Map<String, Object> card = doctorCard(dir, d, at);
                card.put("distanceKm", nearest == null ? null : Math.round(nearest * 10) / 10.0);
                card.put("_score", score);
                doctors.add(card);
            }
            doctors.sort(order(query.sort(), near));
        }
        int doctorTotal = doctors.size();
        doctors = new ArrayList<>(doctors.subList(0, Math.min(size, doctors.size())));
        doctors.forEach(d -> d.remove("_score"));

        // Specialties: published departments and their specialties, with the real number of hospitals offering them.
        // Specialities: those named in the query (any word, aliases and small typos allowed); when the query names
        // none (a place or a hospital), the specialities of the matching hospitals.
        Set<UUID> matchedHospitals = hospitals.stream().map(c -> uuid(c.get("hospitalId"))).collect(Collectors.toSet());
        Map<String, Set<UUID>> named = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Set<UUID>> offered = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        dir.departments().forEach((h, deps) -> {
            if (!allowedHospitals.contains(h)) return;
            for (Map<String, Object> dep : deps) {
                List<String> names = new ArrayList<>();
                names.add(str(dep.get("name")));
                names.addAll(strings(dep.get("specialties")));
                for (String n : names) {
                    if (n == null || n.isBlank()) continue;
                    if (!tokens.isEmpty() && matchesAny(tokens, n)) named.computeIfAbsent(n, k -> new LinkedHashSet<>()).add(h);
                    if (tokens.isEmpty() || matchedHospitals.contains(h)) offered.computeIfAbsent(n, k -> new LinkedHashSet<>()).add(h);
                }
            }
        });
        Map<String, Set<UUID>> specialties = named.isEmpty() ? offered : named;
        List<Map<String, Object>> specialtyList = specialties.entrySet().stream().map(e -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", e.getKey());
            m.put("hospitalCount", e.getValue().size());
            return m;
        }).sorted(Comparator.comparing((Map<String, Object> m) -> -((Integer) m.get("hospitalCount")))).limit(12).toList();

        List<Map<String, Object>> services = new ArrayList<>();
        if (!tokens.isEmpty()) {
            dir.services().forEach((h, list) -> {
                if (!allowedHospitals.contains(h)) return;
                Map<String, Object> f = dir.facilityById().get(h);
                for (Map<String, Object> s : list) {
                    if (!matchesAll(tokens, str(s.get("name")) + " " + str(s.get("category")))) continue;
                    services.add(serviceCard(f, s));
                }
            });
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", q);
        out.put("hospitals", hospitals);
        out.put("hospitalTotal", hospitalTotal);
        out.put("doctors", doctors);
        out.put("doctorTotal", doctorTotal);
        out.put("specialties", specialtyList);
        out.put("services", services.stream().limit(size).toList());
        out.put("serviceTotal", services.size());
        out.put("nearby", near);
        return out;
    }

    public List<Map<String, Object>> suggest(String raw) {
        String q = clean(raw);
        List<String> tokens = tokens(q);
        if (tokens.isEmpty()) return List.of();
        return remembered("suggest", tokens, dir -> suggest(dir, tokens));
    }

    private List<Map<String, Object>> suggest(Directory dir, List<String> tokens) {
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Map<String, Object> f : dir.facilities()) {
            String label = str(f.get("name")) + (f.get("branchName") == null ? "" : " – " + f.get("branchName"));
            if (matchesAll(tokens, label + " " + str(f.get("locality")) + " " + str(f.get("city"))) && seen.add("H" + f.get("hospitalId"))) {
                out.add(suggestion("HOSPITAL", label, join(str(f.get("locality")), str(f.get("city"))), Map.of("hospitalId", f.get("hospitalId"))));
            }
        }
        for (Map<String, Object> d : dir.doctorById().values()) {
            if (matchesAll(tokens, str(d.get("name")) + " " + str(d.get("specialty"))) && seen.add("D" + d.get("staffId"))) {
                out.add(suggestion("DOCTOR", str(d.get("name")), str(d.get("specialty")), Map.of("doctorId", d.get("staffId"))));
            }
        }
        dir.departments().values().stream().flatMap(List::stream).forEach(dep -> {
            List<String> names = new ArrayList<>(strings(dep.get("specialties")));
            names.add(0, str(dep.get("name")));
            for (String n : names) {
                if (n != null && matchesAll(tokens, n) && seen.add("S" + n.toLowerCase(Locale.ROOT))) {
                    out.add(suggestion("SPECIALTY", n, null, Map.of("specialty", n)));
                }
            }
        });
        for (Map<String, Object> f : dir.facilities()) {
            String city = str(f.get("city"));
            if (city != null && matchesAll(tokens, city) && seen.add("C" + city.toLowerCase(Locale.ROOT))) {
                out.add(suggestion("CITY", city, str(f.get("state")), Map.of("city", city)));
            }
        }
        // Prefix matches first, then the order above (hospitals, doctors, specialties, cities).
        String first = tokens.get(0);
        return out.stream().sorted(Comparator.comparing((Map<String, Object> m) -> !str(m.get("label")).toLowerCase(Locale.ROOT).startsWith(first)))
                .limit(8).toList();
    }

    public Map<String, Object> locations() {
        Directory dir = snapshot.get();
        Map<String, Map<String, Object>> cities = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map<String, Object> f : dir.facilities()) {
            String city = str(f.get("city"));
            if (city == null) continue;
            Map<String, Object> c = cities.computeIfAbsent(city, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("city", city);
                m.put("state", f.get("state"));
                m.put("hospitalCount", 0);
                m.put("localities", new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER));
                return m;
            });
            c.put("hospitalCount", (Integer) c.get("hospitalCount") + 1);
            if (f.get("locality") != null) {
                @SuppressWarnings("unchecked") Set<String> l = (Set<String>) c.get("localities");
                l.add(str(f.get("locality")));
            }
        }
        return Map.of("cities", new ArrayList<>(cities.values()), "hospitalCount", dir.facilities().size());
    }

    // ================================================================================================ hospital page

    public Map<String, Object> hospital(UUID hospitalId) {
        Directory dir = snapshot.get();
        Map<String, Object> f = facility(dir, hospitalId);
        Map<String, Object> out = hospitalCard(dir, f);
        out.put("about", f.get("about"));
        out.put("facilities", f.get("facilities"));
        out.put("addressLine1", f.get("addressLine1"));
        out.put("addressLine2", f.get("addressLine2"));
        out.put("district", f.get("district"));
        out.put("state", f.get("state"));
        out.put("postalCode", f.get("postalCode"));
        out.put("country", f.get("country"));
        out.put("latitude", f.get("latitude"));
        out.put("longitude", f.get("longitude"));
        out.put("email", f.get("email"));
        out.put("website", f.get("website"));
        out.put("emergencyPhone", f.get("emergencyPhone"));
        out.put("hours", f.get("hours"));
        out.put("timezone", f.get("timezone"));
        out.put("cancellationPolicy", f.get("cancellationPolicy"));
        out.put("onlinePayment", f.get("onlinePayment"));
        out.put("paymentRequired", f.get("paymentRequired"));
        out.put("showAvailability", f.get("showAvailability"));
        out.put("showFees", f.get("showFees"));
        List<Map<String, Object>> doctors = dir.doctors().getOrDefault(hospitalId, List.of());
        out.put("departments", dir.departments().getOrDefault(hospitalId, List.of()).stream().map(dep -> {
            Map<String, Object> m = new LinkedHashMap<>();
            UUID depId = uuid(dep.get("departmentId"));
            m.put("departmentId", depId);
            m.put("name", dep.get("name"));
            m.put("type", dep.get("type"));
            m.put("description", dep.get("description"));
            m.put("specialties", dep.get("specialties"));
            m.put("imageUrl", imageUrl(dep.get("imageFileId")));
            m.put("doctorCount", doctors.stream().filter(d -> worksIn(d, hospitalId, depId)).count());
            return m;
        }).toList());
        out.put("doctorCount", doctors.size());
        out.put("serviceCount", dir.services().getOrDefault(hospitalId, List.of()).size());
        return out;
    }

    public Map<String, Object> hospitalDoctors(UUID hospitalId, String rawQ, UUID departmentId, LocalDate availableOn) {
        Directory dir = snapshot.get();
        Map<String, Object> f = facility(dir, hospitalId);
        List<String> tokens = tokens(clean(rawQ));
        List<Map<String, Object>> list = dir.doctors().getOrDefault(hospitalId, List.of()).stream()
                .filter(d -> departmentId == null || worksIn(d, hospitalId, departmentId))
                .filter(d -> tokens.isEmpty() || doctorScore(d, tokens, null, "") > 0)
                .map(d -> doctorCard(dir, d, List.of(hospitalId)))
                .sorted(Comparator.comparing(d -> str(d.get("name")))).collect(Collectors.toCollection(ArrayList::new));
        boolean bookable = bool(f.get("onlineBooking")) && bool(f.get("showAvailability"));
        if (bookable && !list.isEmpty()) {
            LocalDate from = availableOn != null ? availableOn : today(f);
            int days = availableOn != null ? 1 : 14;
            try {
                Map<UUID, Map<String, Object>> next = sources.nextAvailable(uuid(f.get("tenantId")), hospitalId,
                                list.stream().map(d -> uuid(d.get("doctorId"))).limit(50).toList(), from, days).stream()
                        .collect(Collectors.toMap(m -> uuid(m.get("doctorId")), m -> m, (a, b) -> a));
                for (Map<String, Object> d : list) {
                    Map<String, Object> n = next.get(uuid(d.get("doctorId")));
                    d.put("nextAvailableDate", n == null ? null : n.get("date"));
                    d.put("nextAvailableTime", n == null ? null : n.get("time"));
                }
                if (availableOn != null) list.removeIf(d -> d.get("nextAvailableDate") == null);
            } catch (RuntimeException ex) {
                log.warn("Next availability not available hospitalId={}: {}", hospitalId, ex.getMessage());
            }
        }
        return Map.of("hospitalId", hospitalId, "doctors", list, "total", list.size(), "availabilityShown", bookable);
    }

    public Map<String, Object> hospitalServices(UUID hospitalId, String rawQ, String type) {
        Directory dir = snapshot.get();
        Map<String, Object> f = facility(dir, hospitalId);
        List<String> tokens = tokens(clean(rawQ));
        List<Map<String, Object>> list = dir.services().getOrDefault(hospitalId, List.of()).stream()
                .filter(s -> type == null || type.isBlank() || type.equalsIgnoreCase(str(s.get("type"))))
                .filter(s -> tokens.isEmpty() || matchesAll(tokens, str(s.get("name")) + " " + str(s.get("category"))))
                .map(s -> serviceCard(f, s)).toList();
        return Map.of("hospitalId", hospitalId, "services", list, "total", list.size());
    }

    // ================================================================================================ doctor page

    @SuppressWarnings("unchecked")
    public Map<String, Object> doctor(UUID doctorId) {
        Directory dir = snapshot.get();
        Map<String, Object> d = Optional.ofNullable(dir.doctorById().get(doctorId))
                .orElseThrow(() -> new ResourceNotFoundException("DOCTOR_NOT_FOUND", "This doctor's profile is not available."));
        Map<String, Object> out = doctorCard(dir, d, doctorHospitals(d));
        out.put("bio", d.get("bio"));
        out.put("languages", d.get("languages"));
        out.put("registrationVerified", d.get("registrationVerified"));
        out.put("secondarySpecialty", d.get("secondarySpecialty"));
        List<Map<String, Object>> facilities = new ArrayList<>();
        for (UUID h : doctorHospitals(d)) {
            Map<String, Object> f = dir.facilityById().get(h);
            if (f == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("hospital", miniHospital(f));
            m.put("departments", ((List<Map<String, Object>>) d.getOrDefault("departments", List.of())).stream()
                    .filter(dep -> h.equals(uuid(dep.get("hospitalId")))).map(dep -> Map.of("departmentId", dep.get("departmentId"),
                            "name", dep.get("departmentName"))).toList());
            m.put("onlineBooking", bool(f.get("onlineBooking")));
            m.put("showAvailability", bool(f.get("showAvailability")));
            List<Map<String, Object>> sessions = List.of();
            try {
                sessions = sources.sessions(uuid(f.get("tenantId")), h, doctorId);
            } catch (RuntimeException ex) {
                log.warn("Doctor sessions not available doctorId={} hospitalId={}: {}", doctorId, h, ex.getMessage());
            }
            Map<UUID, Map<String, Object>> fees = feesFor(sessions);
            m.put("sessions", bool(f.get("showAvailability")) ? sessions.stream().map(s -> {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("day", s.get("day"));
                x.put("startTime", s.get("startTime"));
                x.put("endTime", s.get("endTime"));
                x.put("location", s.get("location"));
                return x;
            }).toList() : List.of());
            m.put("consultationFee", bool(f.get("showFees")) ? lowestFee(sessions, fees) : null);
            facilities.add(m);
        }
        out.put("facilities", facilities);
        return out;
    }

    // ================================================================================================ slots

    public Map<String, Object> slots(UUID hospitalId, UUID doctorId, LocalDate date) {
        Directory dir = snapshot.get();
        Map<String, Object> f = facility(dir, hospitalId);
        Map<String, Object> d = dir.doctorById().get(doctorId);
        if (d == null || !doctorHospitals(d).contains(hospitalId)) {
            throw new ResourceNotFoundException("DOCTOR_NOT_FOUND", "This doctor is not listed at this hospital.");
        }
        LocalDate today = today(f);
        if (date == null || date.isBefore(today) || date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new BusinessRuleException("DATE_OUT_OF_RANGE", "Choose a date from today up to " + MAX_DAYS_AHEAD + " days ahead.");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("hospitalId", hospitalId);
        out.put("doctorId", doctorId);
        out.put("date", date);
        out.put("onlineBooking", bool(f.get("onlineBooking")));
        out.put("onlinePayment", bool(f.get("onlinePayment")));
        out.put("paymentRequired", bool(f.get("paymentRequired")));
        if (!bool(f.get("showAvailability"))) {
            out.put("availabilityShown", false);
            out.put("sessions", List.of());
            return out;
        }
        UUID tenant = uuid(f.get("tenantId"));
        List<Map<String, Object>> sessions = sources.sessions(tenant, hospitalId, doctorId);
        Map<UUID, Map<String, Object>> fees = feesFor(sessions);
        Map<UUID, UUID> serviceOf = new HashMap<>();
        for (Map<String, Object> s : sessions) serviceOf.put(uuid(s.get("scheduleId")), uuid(s.get("consultationServiceId")));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> a : sources.availability(tenant, hospitalId, doctorId, date)) {
            Map<String, Object> s = new LinkedHashMap<>();
            UUID scheduleId = uuid(a.get("scheduleId"));
            s.put("scheduleId", scheduleId);
            s.put("location", a.get("location"));
            s.put("slotMinutes", a.get("slotMinutes"));
            Map<String, Object> fee = fees.get(serviceOf.get(scheduleId));
            s.put("fee", bool(f.get("showFees")) && fee != null ? feeView(fee) : null);
            @SuppressWarnings("unchecked") List<Map<String, Object>> slots = (List<Map<String, Object>>) a.getOrDefault("slots", List.of());
            s.put("slots", slots.stream().map(x -> {
                Map<String, Object> slot = new LinkedHashMap<>();
                slot.put("startTime", x.get("startTime"));
                slot.put("endTime", x.get("endTime"));
                slot.put("available", bool(x.get("bookable")));
                slot.put("reason", bool(x.get("bookable")) ? null : x.get("unavailableReason"));
                return slot;
            }).toList());
            result.add(s);
        }
        out.put("availabilityShown", true);
        out.put("sessions", result);
        return out;
    }

    public Optional<byte[]> image(UUID fileId) {
        DirectorySnapshot.ImageRef ref = snapshot.get().images().get(fileId);
        if (ref == null) return Optional.empty();
        return sources.image(fileId, ref.category(), ref.ownerId());
    }

    // ================================================================================================ cards

    private Map<String, Object> hospitalCard(Directory dir, Map<String, Object> f) {
        UUID id = uuid(f.get("hospitalId"));
        Map<String, Object> m = miniHospital(f);
        m.put("type", f.get("type"));
        m.put("phone", f.get("phone"));
        m.put("emergencyServices", bool(f.get("emergencyServices")));
        m.put("onlineBooking", bool(f.get("onlineBooking")));
        m.put("onlineConsultation", bool(f.get("onlineConsultation")));
        m.put("openNow", openNow(f));
        m.put("open24Hours", open24(f));
        m.put("specialties", dir.departments().getOrDefault(id, List.of()).stream().map(d -> str(d.get("name"))).limit(6).toList());
        m.put("doctorCount", dir.doctors().getOrDefault(id, List.of()).size());
        return m;
    }

    private Map<String, Object> miniHospital(Map<String, Object> f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hospitalId", f.get("hospitalId"));
        m.put("name", f.get("name"));
        m.put("branchName", f.get("branchName"));
        m.put("locality", f.get("locality"));
        m.put("city", f.get("city"));
        m.put("addressLine1", f.get("addressLine1"));
        m.put("logoUrl", imageUrl(f.get("logoFileId")));
        return m;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> doctorCard(Directory dir, Map<String, Object> d, List<UUID> hospitals) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("doctorId", d.get("staffId"));
        m.put("name", d.get("name"));
        m.put("designation", d.get("designation"));
        m.put("specialty", d.get("specialty"));
        m.put("qualifications", d.get("qualifications"));
        m.put("experienceYears", d.get("experienceYears"));
        m.put("languages", d.get("languages"));
        m.put("photoUrl", imageUrl(d.get("photoFileId")));
        m.put("onlineConsultation", bool(d.get("onlineConsultation")));
        m.put("departments", ((List<Map<String, Object>>) d.getOrDefault("departments", List.of())).stream()
                .filter(dep -> hospitals.contains(uuid(dep.get("hospitalId")))).map(dep -> str(dep.get("departmentName"))).distinct().toList());
        m.put("hospitals", hospitals.stream().map(h -> dir.facilityById().get(h)).filter(Objects::nonNull).map(f -> {
            Map<String, Object> x = miniHospital(f);
            x.put("onlineBooking", bool(f.get("onlineBooking")));
            return x;
        }).toList());
        m.put("onlineBooking", hospitals.stream().map(h -> dir.facilityById().get(h)).filter(Objects::nonNull).anyMatch(f -> bool(f.get("onlineBooking"))));
        return m;
    }

    private Map<String, Object> serviceCard(Map<String, Object> f, Map<String, Object> s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("serviceId", s.get("serviceId"));
        m.put("name", s.get("name"));
        m.put("type", s.get("type"));
        m.put("category", s.get("category"));
        m.put("description", s.get("description"));
        m.put("durationMinutes", s.get("durationMinutes"));
        m.put("price", bool(f.get("showFees")) ? feeView(s) : null);
        m.put("hospital", miniHospital(f));
        return m;
    }

    private static Map<String, Object> feeView(Map<String, Object> fee) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("amount", fee.get("totalPrice"));
        m.put("currency", fee.get("currency"));
        m.put("taxIncluded", true);
        return m;
    }

    private Map<UUID, Map<String, Object>> feesFor(List<Map<String, Object>> sessions) {
        Set<UUID> ids = sessions.stream().map(s -> uuid(s.get("consultationServiceId"))).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        try {
            return sources.fees(ids).stream().collect(Collectors.toMap(x -> uuid(x.get("serviceId")), x -> x, (a, b) -> a));
        } catch (RuntimeException ex) {
            log.warn("Fees not available: {}", ex.getMessage());
            return Map.of();
        }
    }

    private static Map<String, Object> lowestFee(List<Map<String, Object>> sessions, Map<UUID, Map<String, Object>> fees) {
        return sessions.stream().map(s -> fees.get(uuid(s.get("consultationServiceId")))).filter(Objects::nonNull)
                .min(Comparator.comparing(x -> new BigDecimal(String.valueOf(x.get("totalPrice"))))).map(PublicDiscoveryService::feeView).orElse(null);
    }

    // ================================================================================================ matching

    private boolean passesFilters(Directory dir, Map<String, Object> f, SearchQuery q) {
        UUID id = uuid(f.get("hospitalId"));
        if (q.type() != null && !q.type().isBlank() && !q.type().equalsIgnoreCase(str(f.get("type")))) return false;
        if (q.city() != null && !q.city().isBlank()) {
            String c = q.city().trim();
            if (!c.equalsIgnoreCase(str(f.get("city"))) && !c.equalsIgnoreCase(str(f.get("district"))) && !c.equalsIgnoreCase(str(f.get("locality")))) {
                return false;
            }
        }
        if (Boolean.TRUE.equals(q.emergency()) && !bool(f.get("emergencyServices"))) return false;
        if (Boolean.TRUE.equals(q.onlineBooking()) && !bool(f.get("onlineBooking"))) return false;
        if (Boolean.TRUE.equals(q.openNow()) && !Boolean.TRUE.equals(openNow(f))) return false;
        if (q.specialty() != null && !q.specialty().isBlank()) {
            List<String> st = tokens(clean(q.specialty()));
            boolean has = dir.departments().getOrDefault(id, List.of()).stream()
                    .anyMatch(d -> matchesAll(st, str(d.get("name")) + " " + String.join(" ", strings(d.get("specialties")))))
                    || dir.doctors().getOrDefault(id, List.of()).stream().anyMatch(d -> matchesAll(st, str(d.get("specialty"))));
            if (!has) return false;
        }
        return true;
    }

    private int hospitalScore(Directory dir, Map<String, Object> f, List<String> tokens) {
        UUID id = uuid(f.get("hospitalId"));
        String name = (str(f.get("name")) + " " + str(f.get("branchName"))).toLowerCase(Locale.ROOT);
        String place = String.join(" ", str(f.get("locality")), str(f.get("city")), str(f.get("district")), str(f.get("postalCode")),
                str(f.get("addressLine1")), str(f.get("type")).replace('_', ' ')).toLowerCase(Locale.ROOT);
        String depts = dir.departments().getOrDefault(id, List.of()).stream()
                .map(d -> str(d.get("name")) + " " + String.join(" ", strings(d.get("specialties")))).collect(Collectors.joining(" ")).toLowerCase(Locale.ROOT);
        String docs = dir.doctors().getOrDefault(id, List.of()).stream().map(d -> str(d.get("name")) + " " + str(d.get("specialty")))
                .collect(Collectors.joining(" ")).toLowerCase(Locale.ROOT);
        String services = dir.services().getOrDefault(id, List.of()).stream().map(s -> str(s.get("name"))).collect(Collectors.joining(" "))
                .toLowerCase(Locale.ROOT);
        String facilities = String.join(" ", strings(f.get("facilities"))).toLowerCase(Locale.ROOT);
        int score = 0;
        for (String t : tokens) {
            int best = 0;
            if (name.startsWith(t)) best = 100;
            else if (has(name, t)) best = 70;
            else if (has(place, t)) best = 45;
            else if (has(depts, t)) best = 35;
            else if (has(docs, t)) best = 25;
            else if (has(services, t) || has(facilities, t)) best = 15;
            if (best == 0) return 0; // every word must match something
            score += best;
        }
        return score;
    }

    private List<String> matchedOn(Directory dir, Map<String, Object> f, List<String> tokens) {
        if (tokens.isEmpty()) return List.of();
        UUID id = uuid(f.get("hospitalId"));
        List<String> out = new ArrayList<>();
        for (Map<String, Object> d : dir.departments().getOrDefault(id, List.of())) {
            String text = str(d.get("name")) + " " + String.join(" ", strings(d.get("specialties")));
            if (matchesAny(tokens, text)) out.add(str(d.get("name")));
        }
        for (Map<String, Object> d : dir.doctors().getOrDefault(id, List.of())) {
            if (matchesAny(tokens, str(d.get("name")) + " " + str(d.get("specialty")))) out.add(str(d.get("name")));
        }
        return out.stream().distinct().limit(3).toList();
    }

    private static int doctorScore(Map<String, Object> d, List<String> tokens, String specialty, String places) {
        String name = str(d.get("name")).toLowerCase(Locale.ROOT);
        String spec = (str(d.get("specialty")) + " " + str(d.get("secondarySpecialty")) + " " + String.join(" ", strings(d.get("qualifications")))
                + " " + departmentNames(d)).toLowerCase(Locale.ROOT);
        if (specialty != null && !specialty.isBlank() && !matchesAll(tokens(clean(specialty)), spec)) return 0;
        if (tokens.isEmpty()) return 1;
        int score = 0;
        int placeOnly = 0;
        for (String t : tokens) {
            int best = name.startsWith(t) || name.contains(" " + t) ? 90 : has(name, t) ? 60 : has(spec, t) ? 40 : has(places, t) ? 10 : 0;
            if (best == 0) return 0;
            if (best == 10) placeOnly++;
            score += best;
        }
        // A place alone ("Hyderabad") finds hospitals, not every doctor there.
        return placeOnly == tokens.size() ? 0 : score;
    }

    @SuppressWarnings("unchecked")
    private static String departmentNames(Map<String, Object> d) {
        return ((List<Map<String, Object>>) d.getOrDefault("departments", List.of())).stream().map(x -> str(x.get("departmentName")))
                .collect(Collectors.joining(" "));
    }

    private static Comparator<Map<String, Object>> order(String sort, boolean near) {
        Comparator<Map<String, Object>> byName = Comparator.comparing(m -> str(m.get("name")).toLowerCase(Locale.ROOT));
        Comparator<Map<String, Object>> byDistance = Comparator.comparing(m -> m.get("distanceKm") == null ? Double.MAX_VALUE : (Double) m.get("distanceKm"));
        Comparator<Map<String, Object>> byScore = Comparator.comparing(m -> -((Integer) m.getOrDefault("_score", 0)));
        if ("name".equalsIgnoreCase(sort)) return byName;
        if ("distance".equalsIgnoreCase(sort) && near) return byDistance.thenComparing(byName);
        return near ? byScore.thenComparing(byDistance).thenComparing(byName) : byScore.thenComparing(byName);
    }

    @SuppressWarnings("unchecked")
    private static List<UUID> doctorHospitals(Map<String, Object> d) {
        return ((List<Map<String, Object>>) d.getOrDefault("hospitals", List.of())).stream().map(h -> uuid(h.get("hospitalId")))
                .filter(Objects::nonNull).distinct().toList();
    }

    @SuppressWarnings("unchecked")
    private static boolean worksIn(Map<String, Object> d, UUID hospitalId, UUID departmentId) {
        return ((List<Map<String, Object>>) d.getOrDefault("departments", List.of())).stream()
                .anyMatch(x -> hospitalId.equals(uuid(x.get("hospitalId"))) && departmentId.equals(uuid(x.get("departmentId"))));
    }

    private static Map<String, Object> facility(Directory dir, UUID hospitalId) {
        Map<String, Object> f = dir.facilityById().get(hospitalId);
        if (f == null) throw new ResourceNotFoundException("HOSPITAL_NOT_FOUND", "This hospital is not listed.");
        return f;
    }

    // ================================================================================================ hours & distance

    @SuppressWarnings("unchecked")
    static Boolean openNow(Map<String, Object> f) {
        List<Map<String, Object>> hours = (List<Map<String, Object>>) f.getOrDefault("hours", List.of());
        if (hours.isEmpty()) return null; // unknown: not shown as open or closed
        ZonedDateTime now = ZonedDateTime.now(zone(f));
        String day = now.getDayOfWeek().name();
        for (Map<String, Object> h : hours) {
            if (!day.equalsIgnoreCase(str(h.get("day")))) continue;
            if (bool(h.get("closed"))) return false;
            if (bool(h.get("open24Hours"))) return true;
            if (h.get("opens") == null || h.get("closes") == null) return null;
            LocalTime opens = LocalTime.parse(str(h.get("opens")));
            LocalTime closes = LocalTime.parse(str(h.get("closes")));
            LocalTime t = now.toLocalTime();
            return closes.isAfter(opens) ? !t.isBefore(opens) && t.isBefore(closes) : !t.isBefore(opens) || t.isBefore(closes);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static boolean open24(Map<String, Object> f) {
        List<Map<String, Object>> hours = (List<Map<String, Object>>) f.getOrDefault("hours", List.of());
        return hours.size() == 7 && hours.stream().allMatch(h -> bool(h.get("open24Hours")));
    }

    private static ZoneId zone(Map<String, Object> f) {
        try {
            return ZoneId.of(str(f.get("timezone")));
        } catch (RuntimeException ex) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    private static LocalDate today(Map<String, Object> f) {
        return LocalDate.now(zone(f));
    }

    static Double distanceKm(double lat, double lng, Map<String, Object> f) {
        if (f == null || f.get("latitude") == null || f.get("longitude") == null) return null;
        double lat2 = ((Number) f.get("latitude")).doubleValue();
        double lng2 = ((Number) f.get("longitude")).doubleValue();
        double dLat = Math.toRadians(lat2 - lat);
        double dLng = Math.toRadians(lng2 - lng);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    // ================================================================================================ text helpers

    static String clean(String q) {
        if (q == null) return "";
        String t = q.replaceAll("[\\p{Cntrl}]", " ").trim();
        return t.length() > 100 ? t.substring(0, 100) : t;
    }

    static List<String> tokens(String q) {
        if (q == null || q.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String t : q.toLowerCase(Locale.ROOT).split("[\\s,./\\-]+")) {
            if (t.length() >= 2 && !STOP.contains(t)) out.add(t);
            if (out.size() == 6) break;
        }
        return out;
    }

    private static final Set<String> STOP = Set.of("in", "at", "near", "the", "for", "and", "of", "dr", "doctor", "hospital", "clinic");

    static boolean matchesAll(List<String> tokens, String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        return tokens.stream().allMatch(k -> has(t, k));
    }

    private static boolean matchesAny(List<String> tokens, String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        return tokens.stream().anyMatch(k -> has(t, k));
    }

    /** Everyday words patients use for a speciality or service. */
    static final Map<String, List<String>> ALIASES = Map.ofEntries(
            Map.entry("heart", List.of("cardio")), Map.entry("cardiac", List.of("cardio")),
            Map.entry("bone", List.of("ortho")), Map.entry("bones", List.of("ortho")), Map.entry("joint", List.of("ortho")),
            Map.entry("child", List.of("paediat", "pediat")), Map.entry("children", List.of("paediat", "pediat")),
            Map.entry("kids", List.of("paediat", "pediat")), Map.entry("paediatrics", List.of("pediat")), Map.entry("pediatrics", List.of("paediat")),
            Map.entry("skin", List.of("dermat")), Map.entry("eye", List.of("ophthal")), Map.entry("eyes", List.of("ophthal")),
            Map.entry("women", List.of("gynae", "gyne", "obstet")), Map.entry("pregnancy", List.of("obstet", "gynae", "gyne")),
            Map.entry("brain", List.of("neuro")), Map.entry("nerve", List.of("neuro")), Map.entry("kidney", List.of("nephro")),
            Map.entry("teeth", List.of("dent")), Map.entry("tooth", List.of("dent")), Map.entry("lungs", List.of("pulmon")),
            Map.entry("stomach", List.of("gastro")), Map.entry("ent", List.of("ear", "otorhino")),
            Map.entry("blood", List.of("lab", "patholog", "haemat", "hemat")), Map.entry("xray", List.of("x-ray", "radiol")),
            Map.entry("scan", List.of("radiol", "imaging", "mri", "ct ", "ultrasound")), Map.entry("physio", List.of("physiother")),
            Map.entry("orthopaedics", List.of("orthoped")), Map.entry("orthopedics", List.of("orthopaed")));

    /**
     * Does the (lower-case) text contain the word: directly, through an everyday alias, or with a small typo
     * (one letter for words of 5–7 letters, two for longer ones; also while the word is still being typed).
     */
    static boolean has(String text, String token) {
        if (text == null || text.isEmpty()) return false;
        if (text.contains(token)) return true;
        for (String alias : ALIASES.getOrDefault(token, List.of())) {
            if (text.contains(alias)) return true;
        }
        if (token.length() < 5 || token.chars().anyMatch(Character::isDigit)) return false;
        int allowed = token.length() >= 8 ? 2 : 1;
        for (String word : text.split("[^\\p{L}]+")) {
            if (word.length() < 4) continue;
            if (distance(word, token, allowed) <= allowed) return true;
            if (word.length() > token.length() && distance(word.substring(0, token.length()), token, allowed) <= allowed) return true;
        }
        return false;
    }

    /** Edit distance, stopping early once it is known to exceed {@code max}. */
    static int distance(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) return max + 1;
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            int rowMin = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                rowMin = Math.min(rowMin, cur[j]);
            }
            if (rowMin > max) return max + 1;
            int[] swap = prev;
            prev = cur;
            cur = swap;
        }
        return prev[b.length()];
    }

    private static Map<String, Object> suggestion(String type, String label, String sub, Map<String, Object> target) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("label", label);
        m.put("sublabel", sub);
        m.putAll(target);
        return m;
    }

    private static String imageUrl(Object fileId) {
        return fileId == null ? null : IMAGE_PATH + fileId;
    }

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String join(String a, String b) {
        return a.isBlank() ? b : b.isBlank() ? a : a + ", " + b;
    }

    @SuppressWarnings("unchecked")
    static List<String> strings(Object o) {
        if (o instanceof List<?> l) return l.stream().filter(Objects::nonNull).map(String::valueOf).toList();
        return List.of();
    }

    static boolean bool(Object o) {
        return Boolean.TRUE.equals(o) || "true".equals(String.valueOf(o));
    }

    static DayOfWeek day(String s) {
        return DayOfWeek.valueOf(s.toUpperCase(Locale.ROOT));
    }
}
