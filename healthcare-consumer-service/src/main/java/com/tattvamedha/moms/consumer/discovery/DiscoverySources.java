package com.tattvamedha.moms.consumer.discovery;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * The owners' service-token-only discovery projections. Each owner decides what is published and returns public
 * fields only; this service combines them. Nothing here is reachable from outside (gateway blocks internal paths).
 */
@Component
public class DiscoverySources {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    private final InternalServiceClient client;

    public DiscoverySources(InternalServiceClient client) {
        this.client = client;
    }

    public List<Map<String, Object>> facilities() {
        return client.getOptional("hospital-service", "/api/v1/internal/discovery/facilities", null, null, LIST).orElse(List.of());
    }

    public Map<String, Object> booking(UUID hospitalId) {
        return client.getOptional("hospital-service", "/api/v1/internal/discovery/facilities/" + hospitalId + "/booking", null, null, MAP)
                .orElse(Map.of());
    }

    public List<Map<String, Object>> departments(Collection<UUID> hospitalIds) {
        if (hospitalIds.isEmpty()) return List.of();
        return client.getOptional("department-service", "/internal/discovery/departments?hospitalIds=" + csv(hospitalIds), null, null, LIST)
                .orElse(List.of());
    }

    public List<Map<String, Object>> doctors(Collection<UUID> hospitalIds) {
        if (hospitalIds.isEmpty()) return List.of();
        return client.getOptional("administration-service", "/api/v1/administration/internal/discovery/doctors?hospitalIds=" + csv(hospitalIds),
                null, null, LIST).orElse(List.of());
    }

    public List<Map<String, Object>> services(Collection<UUID> hospitalIds) {
        if (hospitalIds.isEmpty()) return List.of();
        return client.getOptional("healthcare-service-catalog-service",
                "/api/v1/healthcare-services/internal/discovery/services?hospitalIds=" + csv(hospitalIds), null, null, LIST).orElse(List.of());
    }

    public List<Map<String, Object>> fees(Collection<UUID> serviceIds) {
        if (serviceIds.isEmpty()) return List.of();
        return client.getOptional("healthcare-service-catalog-service",
                "/api/v1/healthcare-services/internal/discovery/fees?serviceIds=" + csv(serviceIds), null, null, LIST).orElse(List.of());
    }

    public List<Map<String, Object>> sessions(UUID tenantId, UUID hospitalId, UUID doctorId) {
        return client.getOptional("appointment-service", "/api/v1/appointments/internal/discovery/sessions?doctorId=" + doctorId,
                tenantId, hospitalId, LIST).orElse(List.of());
    }

    public List<Map<String, Object>> availability(UUID tenantId, UUID hospitalId, UUID doctorId, LocalDate date) {
        return client.getOptional("appointment-service", "/api/v1/appointments/internal/discovery/availability?doctorId=" + doctorId + "&date=" + date,
                tenantId, hospitalId, LIST).orElse(List.of());
    }

    public List<Map<String, Object>> nextAvailable(UUID tenantId, UUID hospitalId, Collection<UUID> doctorIds, LocalDate from, int days) {
        if (doctorIds.isEmpty()) return List.of();
        return client.getOptional("appointment-service", "/api/v1/appointments/internal/discovery/next-available?doctorIds=" + csv(doctorIds)
                + "&from=" + from + "&days=" + days, tenantId, hospitalId, LIST).orElse(List.of());
    }

    public Optional<byte[]> image(UUID fileId, String category, UUID ownerId) {
        return client.getOptional("records-service", "/api/v1/files/internal/" + fileId + "/public-image?category=" + category + "&ownerId=" + ownerId,
                null, null, new ParameterizedTypeReference<byte[]>() { });
    }

    private static String csv(Collection<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(","));
    }
}
