package com.tattvamedha.moms.tenant.controller;

import com.tattvamedha.moms.tenant.dto.ModuleInfoResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/tenants/v1")
public class ModuleInfoController {
    @GetMapping("/module-info")
    @PreAuthorize("hasAuthority('tenant.view') or hasAuthority('platform.admin')")
    public ModuleInfoResponse moduleInfo() {
        return new ModuleInfoResponse("tenant-service", "Organizations, hospital groups, subscriptions and module activation.",
                List.of("controller", "dto", "service", "mapper", "entity", "repository", "specification", "validation", "event"));
    }
}
