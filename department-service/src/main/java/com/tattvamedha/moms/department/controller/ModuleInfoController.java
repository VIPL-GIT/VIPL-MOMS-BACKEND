package com.tattvamedha.moms.department.controller;

import com.tattvamedha.moms.department.dto.ModuleInfoResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/departments/v1")
public class ModuleInfoController {
    @GetMapping("/module-info")
    @PreAuthorize("hasAuthority('department.view') or hasAuthority('platform.admin')")
    public ModuleInfoResponse moduleInfo() {
        return new ModuleInfoResponse("department-service", "Department hierarchy, specialties, locations, service mappings and operational configuration.",
                List.of("controller", "dto", "service", "mapper", "entity", "repository", "specification", "validation", "event"));
    }
}
