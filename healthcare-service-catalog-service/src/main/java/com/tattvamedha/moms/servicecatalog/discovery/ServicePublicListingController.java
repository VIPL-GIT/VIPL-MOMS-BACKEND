package com.tattvamedha.moms.servicecatalog.discovery;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Which catalogue services a hospital shows publicly (opt-in, audited), and the service-token-only projections the
 * public discovery API reads: listed services and the patient-facing consultation fee of a service.
 */
@RestController
public class ServicePublicListingController {

    public record Item(UUID serviceId, boolean listed) {
    }

    private static final String FEE_SQL = """
            SELECT s.id, s.tenant_id, s.hospital_id, s.department_id, s.name, s.service_type, s.description, s.duration_minutes,
                   s.tax_percent, c.name AS category,
                   COALESCE((SELECT p.price FROM price_list_entries p WHERE p.service_id = s.id AND p.status = 'ACTIVE'
                             AND p.tariff_class = 'GENERAL' AND p.effective_from <= CURRENT_DATE
                             AND (p.effective_to IS NULL OR p.effective_to >= CURRENT_DATE)
                             ORDER BY p.effective_from DESC LIMIT 1), s.base_price) AS unit_price,
                   s.public_listed
            FROM healthcare_services s JOIN service_categories c ON c.id = s.category_id
            WHERE s.status = 'ACTIVE' AND""";

    private final JdbcTemplate jdbc;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    private final String currency;

    public ServicePublicListingController(JdbcTemplate jdbc, ScopeResolver scopes, AuditPublisher audit,
                                          @org.springframework.beans.factory.annotation.Value("${moms.discovery.currency:INR}") String currency) {
        this.currency = currency;
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.audit = audit;
    }

    @GetMapping("/api/v1/healthcare-services/public-listing")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read','healthcare.service.manage')")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listing() {
        Scope scope = scopes.hospitalScope();
        return jdbc.query("SELECT id, name, service_type, status, public_listed FROM healthcare_services WHERE tenant_id = ? AND hospital_id = ? "
                + "ORDER BY service_type, name", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("serviceId", rs.getObject(1, UUID.class));
            m.put("name", rs.getString(2));
            m.put("type", rs.getString(3));
            m.put("status", rs.getString(4));
            m.put("listed", rs.getBoolean(5));
            return m;
        }, scope.tenantId(), scope.hospitalId());
    }

    @PutMapping("/api/v1/healthcare-services/public-listing")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    @Transactional
    public List<Map<String, Object>> update(@RequestBody List<Item> items) {
        Scope scope = scopes.hospitalScope();
        for (Item item : items == null ? List.<Item>of() : items) {
            if (item.serviceId() == null) throw new BusinessRuleException("SERVICE_REQUIRED", "Each item needs a service.");
            List<Boolean> current = jdbc.queryForList("SELECT public_listed FROM healthcare_services WHERE id = ? AND tenant_id = ? AND hospital_id = ?",
                    Boolean.class, item.serviceId(), scope.tenantId(), scope.hospitalId());
            if (current.isEmpty()) throw new BusinessRuleException("SERVICE_NOT_IN_HOSPITAL", "A service in the list does not belong to this hospital.");
            if (Objects.equals(current.get(0), item.listed())) continue;
            jdbc.update("UPDATE healthcare_services SET public_listed = ?, updated_at = NOW() WHERE id = ?", item.listed(), item.serviceId());
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, item.listed() ? "SERVICE_PUBLIC_LISTING_ON" : "SERVICE_PUBLIC_LISTING_OFF",
                    "HealthcareService", item.serviceId(), null, "Public listing " + (item.listed() ? "on" : "off"));
        }
        return listing();
    }

    /** Service tokens only: listed, active services of the given hospitals with their patient-facing price. */
    @GetMapping("/api/v1/healthcare-services/internal/discovery/services")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> published(@RequestParam String hospitalIds) {
        List<Object> ids = new ArrayList<>(parse(hospitalIds));
        if (ids.isEmpty()) return List.of();
        return jdbc.query(FEE_SQL + " s.public_listed AND s.hospital_id IN (" + marks(ids.size()) + ") ORDER BY c.name, s.name",
                (rs, i) -> row(rs), ids.toArray());
    }

    /** Service tokens only: fees of the given services (consultation services of doctor schedules), listed or not. */
    @GetMapping("/api/v1/healthcare-services/internal/discovery/fees")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> fees(@RequestParam String serviceIds) {
        List<Object> ids = new ArrayList<>(parse(serviceIds));
        if (ids.isEmpty()) return List.of();
        return jdbc.query(FEE_SQL + " s.id IN (" + marks(ids.size()) + ")", (rs, i) -> row(rs), ids.toArray());
    }

    private Map<String, Object> row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("serviceId", rs.getObject("id", UUID.class));
        m.put("tenantId", rs.getObject("tenant_id", UUID.class));
        m.put("hospitalId", rs.getObject("hospital_id", UUID.class));
        m.put("departmentId", rs.getObject("department_id", UUID.class));
        m.put("name", rs.getString("name"));
        m.put("type", rs.getString("service_type"));
        m.put("category", rs.getString("category"));
        m.put("description", rs.getBoolean("public_listed") ? rs.getString("description") : null);
        m.put("durationMinutes", rs.getObject("duration_minutes"));
        BigDecimal unit = rs.getBigDecimal("unit_price");
        BigDecimal tax = rs.getBigDecimal("tax_percent") == null ? BigDecimal.ZERO : rs.getBigDecimal("tax_percent");
        m.put("price", unit);
        m.put("taxPercent", tax);
        m.put("totalPrice", unit == null ? null : unit.add(unit.multiply(tax).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP));
        m.put("currency", currency);
        return m;
    }

    private static List<UUID> parse(String csv) {
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).limit(500).map(UUID::fromString).toList();
    }

    private static String marks(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }
}
