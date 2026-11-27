package com.tattvamedha.moms.auth.service.impl;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.AccessPolicyViolationException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.mapper.UserMapper;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.common.api.PageResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrator user directory: server-side search (name, username, email, phone, staff code) and filters (roles,
 * organisation, hospital, department, status, locked, web/mobile access, email verification, activation, user type),
 * always inside the administrator's own scope:
 * <ul>
 *   <li>platform administrators: everyone (organisation and hospital are optional filters);</li>
 *   <li>organisation administrators: their organisation; a hospital filter narrows to one of its hospitals;</li>
 *   <li>hospital administrators: their hospital only (asking for another hospital is refused).</li>
 * </ul>
 * A user belongs to a hospital when it is their primary hospital or they hold an active role there.
 */
@Service
public class UserDirectorySearch {

    private static final Logger log = LoggerFactory.getLogger(UserDirectorySearch.class);
    public static final int MAX_SIZE = 200;
    private static final Map<String, String> SORT = Map.of(
            "displayName", "lower(u.display_name)", "username", "u.normalized_username", "accountStatus", "u.account_status",
            "userType", "u.user_type", "lastLoginAt", "u.last_login_at", "registeredAt", "u.registered_at", "createdAt", "u.created_at");
    private static final String ACTIVE_ASSIGNMENT = "a.status = 'ACTIVE' AND a.effective_from <= now()"
            + " AND (a.effective_until IS NULL OR a.effective_until > now())";

    private final NamedParameterJdbcTemplate jdbc;
    private final UserAccountRepository users;
    private final UserMapper mapper;

    public UserDirectorySearch(NamedParameterJdbcTemplate jdbc, UserAccountRepository users, UserMapper mapper) {
        this.jdbc = jdbc;
        this.users = users;
        this.mapper = mapper;
    }

    /** Search and filters as sent by the portal. Empty values mean "not filtered". */
    public record Criteria(String search, String status, String roles, UUID tenantId, UUID hospitalId, UUID departmentId,
                           Boolean locked, Boolean webAccess, Boolean mobileAccess, Boolean emailVerified, String activation,
                           String userType, int page, int size, String sort) {
    }

    /** One role a user holds (name for display, code for filtering). */
    public record RoleChip(String code, String name, UUID hospitalId) {
    }

    /** A user row: the account (never secrets) plus roles, hospitals and whether sign-in is temporarily locked. */
    public record UserListItem(@JsonUnwrapped UserResponse user, List<RoleChip> roles, List<UUID> hospitalIds, boolean locked) {
    }

    @Transactional(readOnly = true)
    public PageResponse<UserListItem> search(UserAccount actor, boolean platform, Criteria c) {
        if (c.page() < 0) throw new InvalidRequestException("Page number cannot be negative");
        if (c.size() < 1 || c.size() > MAX_SIZE) throw new InvalidRequestException("Page size must be between 1 and " + MAX_SIZE);
        MapSqlParameterSource p = new MapSqlParameterSource();
        List<String> where = new ArrayList<>();

        // ---- scope (never wider than the administrator's own)
        UUID tenant = c.tenantId();
        UUID hospital = c.hospitalId();
        if (!platform) {
            if (actor.getOrganizationId() == null) {
                throw new AccessPolicyViolationException("Administrator has no tenant or hospital scope");
            }
            if (tenant != null && !tenant.equals(actor.getOrganizationId())) {
                throw new AccessPolicyViolationException("You can only search users of your own organisation.");
            }
            tenant = actor.getOrganizationId();
            if (actor.getPrimaryHospitalId() != null) {
                if (hospital != null && !hospital.equals(actor.getPrimaryHospitalId())) {
                    throw new AccessPolicyViolationException("You can only search users of your own hospital.");
                }
                hospital = actor.getPrimaryHospitalId();
            }
            where.add("u.prime_super_admin = false");
        }
        if (tenant != null) {
            where.add("u.organization_id = :tenant");
            p.addValue("tenant", tenant);
        }
        if (hospital != null) {
            where.add("(u.primary_hospital_id = :hospital OR EXISTS (SELECT 1 FROM auth_user_role_assignments a WHERE a.user_account_id = u.id"
                    + " AND a.hospital_id = :hospital AND " + ACTIVE_ASSIGNMENT + "))");
            p.addValue("hospital", hospital);
        }
        if (c.departmentId() != null) {
            where.add("(u.primary_department_id = :department OR EXISTS (SELECT 1 FROM auth_user_role_assignments a WHERE"
                    + " a.user_account_id = u.id AND a.department_id = :department AND " + ACTIVE_ASSIGNMENT + "))");
            p.addValue("department", c.departmentId());
        }

        // ---- search text: name, username, email, staff code (person/staff reference) and phone digits
        String term = c.search() == null ? "" : c.search().strip();
        if (term.length() > 100) throw new InvalidRequestException("Search text is too long");
        if (!term.isEmpty()) {
            List<String> any = new ArrayList<>(List.of("lower(u.display_name) LIKE :q ESCAPE '\\'", "u.normalized_username LIKE :q ESCAPE '\\'",
                    "u.normalized_email LIKE :q ESCAPE '\\'", "CAST(u.staff_id AS text) = :raw"));
            p.addValue("q", "%" + escape(term.toLowerCase(Locale.ROOT)) + "%");
            p.addValue("raw", term.toLowerCase(Locale.ROOT));
            String digits = term.replaceAll("[^0-9]", "");
            // Only a phone-looking query (digits with + - ( ) . or spaces) searches phone numbers; "hsa.1234" is a username.
            if (digits.length() >= 4 && term.matches("[+0-9 ()\\-.]+")) {
                // Phone: compare digits only, so "+91 98765 43210", "98765-43210" and "9876543210" all match. A number
                // typed with a country code also matches a stored national number (last 10 digits), and vice versa.
                any.add("regexp_replace(coalesce(u.normalized_mobile, ''), '[^0-9]', '', 'g') LIKE :phone");
                p.addValue("phone", "%" + digits + "%");
                if (digits.length() > 10) {
                    any.add("regexp_replace(coalesce(u.normalized_mobile, ''), '[^0-9]', '', 'g') LIKE :national");
                    p.addValue("national", "%" + digits.substring(digits.length() - 10));
                }
            }
            where.add("(" + String.join(" OR ", any) + ")");
        }

        // ---- filters
        List<String> statuses = csv(c.status());
        if (!statuses.isEmpty() && !statuses.contains("ALL")) {
            List<String> names = new ArrayList<>();
            for (String s : statuses) {
                if ("ANY_ACTIVE".equals(s)) {
                    Arrays.stream(AccountStatus.values()).filter(x -> x != AccountStatus.ARCHIVED).forEach(x -> names.add(x.name()));
                } else {
                    try {
                        names.add(AccountStatus.valueOf(s).name());
                    } catch (IllegalArgumentException ex) {
                        throw new InvalidRequestException("Unknown account status filter");
                    }
                }
            }
            where.add("u.account_status IN (:statuses)");
            p.addValue("statuses", names);
        }
        List<String> roles = csv(c.roles());
        if (!roles.isEmpty()) {
            where.add("EXISTS (SELECT 1 FROM auth_user_role_assignments a JOIN auth_roles r ON r.id = a.role_id WHERE a.user_account_id = u.id"
                    + " AND upper(r.code) IN (:roles) AND " + ACTIVE_ASSIGNMENT + (hospital != null ? " AND (a.hospital_id IS NULL OR a.hospital_id = :hospital)" : "") + ")");
            p.addValue("roles", roles);
        }
        if (c.locked() != null) {
            where.add(c.locked() ? "u.locked_until > now()" : "(u.locked_until IS NULL OR u.locked_until <= now())");
        }
        if (c.webAccess() != null) {
            where.add("u.web_access_enabled = :web");
            p.addValue("web", c.webAccess());
        }
        if (c.mobileAccess() != null) {
            where.add("u.mobile_access_enabled = :mobile");
            p.addValue("mobile", c.mobileAccess());
        }
        if (c.emailVerified() != null) {
            where.add("u.email_verified = :emailVerified");
            p.addValue("emailVerified", c.emailVerified());
        }
        if (c.activation() != null && !c.activation().isBlank()) {
            switch (c.activation().trim().toUpperCase(Locale.ROOT)) {
                case "PENDING" -> where.add("(u.first_login_setup_required = true OR u.account_status = 'PENDING_ACTIVATION')");
                case "COMPLETED" -> where.add("(u.first_login_setup_required = false AND u.account_status <> 'PENDING_ACTIVATION')");
                default -> throw new InvalidRequestException("Unknown activation filter");
            }
        }
        if (c.userType() != null && !c.userType().isBlank()) {
            try {
                p.addValue("userType", UserType.valueOf(c.userType().trim().toUpperCase(Locale.ROOT)).name());
            } catch (IllegalArgumentException ex) {
                throw new InvalidRequestException("Unknown user type filter");
            }
            where.add("u.user_type = :userType");
        }

        // ---- sort and page (stable: id last)
        String requested = c.sort() == null || c.sort().isBlank() ? "displayName,asc" : c.sort();
        String[] parts = requested.split(",");
        String column = SORT.get(parts[0].trim());
        if (column == null) throw new InvalidRequestException("Sorting by '" + parts[0].trim() + "' is not supported");
        String direction = parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim()) ? "DESC" : "ASC";
        String filter = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        Long total = jdbc.queryForObject("SELECT count(*) FROM auth_user_accounts u" + filter, p, Long.class);
        p.addValue("limit", c.size()).addValue("offset", (long) c.page() * c.size());
        List<UUID> ids = jdbc.queryForList("SELECT u.id FROM auth_user_accounts u" + filter + " ORDER BY " + column + " " + direction
                + " NULLS LAST, u.id LIMIT :limit OFFSET :offset", p, UUID.class);

        Map<UUID, UserAccount> byId = users.findAllById(ids).stream().collect(Collectors.toMap(UserAccount::getId, Function.identity()));
        Map<UUID, List<RoleChip>> rolesByUser = new LinkedHashMap<>();
        Map<UUID, Set<UUID>> hospitalsByUser = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            jdbc.query("SELECT a.user_account_id, r.code, r.name, a.hospital_id FROM auth_user_role_assignments a JOIN auth_roles r"
                            + " ON r.id = a.role_id WHERE a.user_account_id IN (:ids) AND " + ACTIVE_ASSIGNMENT + " ORDER BY r.name",
                    new MapSqlParameterSource("ids", ids), rs -> {
                        UUID user = rs.getObject(1, UUID.class);
                        UUID h = rs.getObject(4, UUID.class);
                        List<RoleChip> list = rolesByUser.computeIfAbsent(user, k -> new ArrayList<>());
                        RoleChip chip = new RoleChip(rs.getString(2), rs.getString(3), h);
                        if (!list.contains(chip)) list.add(chip);
                        if (h != null) hospitalsByUser.computeIfAbsent(user, k -> new java.util.LinkedHashSet<>()).add(h);
                    });
        }
        Instant now = Instant.now();
        List<UserListItem> rows = ids.stream().map(byId::get).filter(Objects::nonNull).map(u -> {
            Set<UUID> hs = new java.util.LinkedHashSet<>();
            if (u.getPrimaryHospitalId() != null) hs.add(u.getPrimaryHospitalId());
            hs.addAll(hospitalsByUser.getOrDefault(u.getId(), Set.of()));
            return new UserListItem(mapper.toResponse(u), rolesByUser.getOrDefault(u.getId(), List.of()), List.copyOf(hs),
                    u.getLockedUntil() != null && u.getLockedUntil().isAfter(now));
        }).toList();
        log.debug("User directory actorId={} platform={} tenant={} hospital={} filters={} total={}", actor.getId(), platform, tenant,
                hospital, where.size(), total);
        return PageResponse.of(new PageImpl<>(rows, PageRequest.of(c.page(), c.size()), total == null ? 0 : total), Function.identity());
    }

    private static List<String> csv(String v) {
        if (v == null || v.isBlank()) return List.of();
        return Arrays.stream(v.split(",")).map(s -> s.trim().toUpperCase(Locale.ROOT)).filter(s -> !s.isEmpty()).distinct().toList();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
