package com.tattvamedha.moms.consumer.discovery;

import com.tattvamedha.moms.common.api.ApiResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public healthcare discovery — read-only and open without sign-in (GET only; see
 * {@code moms.platform.security.public-get-paths}). Returns published, public fields only. Booking itself needs a
 * signed-in patient account and goes through the appointment service, which re-checks everything.
 */
@RestController
@RequestMapping("/api/v1/public/discovery")
public class PublicDiscoveryController {

    private final PublicDiscoveryService discovery;

    public PublicDiscoveryController(PublicDiscoveryService discovery) {
        this.discovery = discovery;
    }

    @GetMapping("/search")
    public ApiResponse<Map<String, Object>> search(@RequestParam(required = false) String q,
                                                   @RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng,
                                                   @RequestParam(required = false) String city, @RequestParam(required = false) Double radiusKm,
                                                   @RequestParam(required = false) String type, @RequestParam(required = false) String specialty,
                                                   @RequestParam(required = false) Boolean emergency,
                                                   @RequestParam(required = false) Boolean onlineBooking,
                                                   @RequestParam(required = false) Boolean openNow,
                                                   @RequestParam(required = false) String sort, @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(discovery.search(new PublicDiscoveryService.SearchQuery(q, lat, lng, city, radiusKm, type, specialty,
                emergency, onlineBooking, openNow, sort, size)));
    }

    @GetMapping("/suggest")
    public ApiResponse<List<Map<String, Object>>> suggest(@RequestParam(required = false) String q) {
        return ApiResponse.ok(discovery.suggest(q));
    }

    @GetMapping("/locations")
    public ApiResponse<Map<String, Object>> locations() {
        return ApiResponse.ok(discovery.locations());
    }

    @GetMapping("/hospitals/{hospitalId}")
    public ApiResponse<Map<String, Object>> hospital(@PathVariable UUID hospitalId) {
        return ApiResponse.ok(discovery.hospital(hospitalId));
    }

    @GetMapping("/hospitals/{hospitalId}/doctors")
    public ApiResponse<Map<String, Object>> hospitalDoctors(@PathVariable UUID hospitalId, @RequestParam(required = false) String q,
                                                            @RequestParam(required = false) UUID departmentId,
                                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(discovery.hospitalDoctors(hospitalId, q, departmentId, date));
    }

    @GetMapping("/hospitals/{hospitalId}/services")
    public ApiResponse<Map<String, Object>> hospitalServices(@PathVariable UUID hospitalId, @RequestParam(required = false) String q,
                                                             @RequestParam(required = false) String type) {
        return ApiResponse.ok(discovery.hospitalServices(hospitalId, q, type));
    }

    @GetMapping("/hospitals/{hospitalId}/doctors/{doctorId}/slots")
    public ApiResponse<Map<String, Object>> slots(@PathVariable UUID hospitalId, @PathVariable UUID doctorId,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(discovery.slots(hospitalId, doctorId, date));
    }

    @GetMapping("/doctors/{doctorId}")
    public ApiResponse<Map<String, Object>> doctor(@PathVariable UUID doctorId) {
        return ApiResponse.ok(discovery.doctor(doctorId));
    }

    /** A published logo, department picture or doctor photo; anything else is "not found". */
    @GetMapping("/images/{fileId}")
    public ResponseEntity<byte[]> image(@PathVariable UUID fileId) {
        return discovery.image(fileId).map(bytes -> ResponseEntity.ok()
                        .contentType(sniff(bytes))
                        .cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(10)).cachePublic())
                        .header("X-Content-Type-Options", "nosniff")
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    static MediaType sniff(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return MediaType.IMAGE_PNG;
        if (b.length > 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return MediaType.IMAGE_JPEG;
        if (b.length > 11 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
