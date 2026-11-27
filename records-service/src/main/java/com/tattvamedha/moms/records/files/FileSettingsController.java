package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.records.files.FileSettingsService.Level;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Settings → File &amp; Media Management. The platform sets the rules and ceilings; an organisation or hospital may
 * only make them stricter, and only within its own scope.
 */
@RestController
@RequestMapping("/api/v1/files/settings")
public class FileSettingsController {

    private static final String ANY_MANAGER = "hasAnyAuthority('files.settings.platform.manage', "
            + "'files.settings.tenant.manage', 'files.settings.hospital.manage')";

    private final FileSettingsService settings;
    private final ScopeResolver scopes;

    public FileSettingsController(FileSettingsService settings, ScopeResolver scopes) {
        this.settings = settings;
        this.scopes = scopes;
    }

    /** One level's own values, what it inherits, the result, and whether the caller may change it. */
    @GetMapping("/{level}")
    @PreAuthorize(ANY_MANAGER)
    public ApiResponse<Map<String, Object>> get(@PathVariable Level level, @RequestParam(required = false) UUID tenantId,
                                                @RequestParam(required = false) UUID hospitalId) {
        Target t = target(level, tenantId, hospitalId, false);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("level", level);
        out.put("tenantId", t.tenantId());
        out.put("hospitalId", t.hospitalId());
        out.put("values", settings.levelValues(level, t.tenantId(), t.hospitalId()));
        out.put("inherited", settings.parentOf(level, t.tenantId()));
        out.put("effective", settings.effective(t.tenantId(), t.hospitalId()));
        out.put("defaults", FileSettings.defaults());
        out.put("ceilingBytes", settings.ceilingBytes());
        out.put("canEdit", canEdit(level, t));
        return ApiResponse.ok(out);
    }

    @PutMapping("/{level}")
    @PreAuthorize(ANY_MANAGER)
    public ApiResponse<FileSettings> save(@PathVariable Level level, @RequestParam(required = false) UUID tenantId,
                                          @RequestParam(required = false) UUID hospitalId, @RequestBody FileSettings values) {
        Target t = target(level, tenantId, hospitalId, true);
        return ApiResponse.ok("FILE_SETTINGS_SAVED", "Upload rules saved.",
                settings.save(level, t.tenantId(), t.hospitalId(), values, ActorResolver.current().userId()));
    }

    @GetMapping("/{level}/history")
    @PreAuthorize(ANY_MANAGER)
    public ApiResponse<List<FileSettingsService.HistoryEntry>> history(@PathVariable Level level,
                                                                       @RequestParam(required = false) UUID tenantId,
                                                                       @RequestParam(required = false) UUID hospitalId) {
        Target t = target(level, tenantId, hospitalId, false);
        return ApiResponse.ok(settings.history(level, t.tenantId(), t.hospitalId(), 30));
    }

    private record Target(UUID tenantId, UUID hospitalId) {
    }

    /** Resolves and checks the organisation/hospital a level refers to. Writing needs that level's permission. */
    private Target target(Level level, UUID tenantId, UUID hospitalId, boolean write) {
        CurrentActor actor = ActorResolver.current();
        boolean platform = actor.primeSuperAdmin() || actor.has("files.settings.platform.manage");
        switch (level) {
            case PLATFORM -> {
                if (write && !platform) deny();
                return new Target(null, null);
            }
            case TENANT -> {
                UUID tenant = platform ? tenantId : actor.tenantId();
                if (tenant == null) throw new BusinessRuleException("TENANT_CONTEXT_REQUIRED", "Please select an organisation first.");
                if (!platform && tenantId != null && !tenantId.equals(actor.tenantId())) deny();
                if (write && !platform && !actor.has("files.settings.tenant.manage")) deny();
                // Reading is allowed to hospital administrators too: they work within their organisation's rules.
                return new Target(tenant, null);
            }
            default -> {
                if (hospitalId == null) throw new BusinessRuleException("HOSPITAL_CONTEXT_REQUIRED", "Please select a hospital first.");
                if (!platform && actor.hospitalId() != null && !actor.hospitalId().equals(hospitalId)
                        && !actor.has("files.settings.tenant.manage")) deny();
                // A hospital administrator's own hospital belongs to their organisation (signed token); others are looked up.
                UUID owner = !platform && hospitalId.equals(actor.hospitalId()) ? actor.tenantId() : scopes.tenantOfHospital(hospitalId);
                if (!platform && !owner.equals(actor.tenantId())) deny();
                if (write && !platform && !actor.has("files.settings.hospital.manage") && !actor.has("files.settings.tenant.manage")) deny();
                return new Target(owner, hospitalId);
            }
        }
    }

    private static boolean canEdit(Level level, Target t) {
        CurrentActor actor = ActorResolver.current();
        if (actor.primeSuperAdmin() || actor.has("files.settings.platform.manage")) return true;
        return switch (level) {
            case PLATFORM -> false;
            case TENANT -> actor.has("files.settings.tenant.manage");
            case HOSPITAL -> actor.has("files.settings.hospital.manage") || actor.has("files.settings.tenant.manage");
        };
    }

    private static void deny() {
        throw new ScopeViolationException("FILE_SETTINGS_DENIED", "You cannot change upload rules at this level.");
    }
}
