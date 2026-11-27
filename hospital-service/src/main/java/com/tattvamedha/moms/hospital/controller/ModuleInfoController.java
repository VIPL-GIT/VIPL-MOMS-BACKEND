package com.tattvamedha.moms.hospital.controller;

import com.tattvamedha.moms.hospital.dto.ModuleInfoResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/hospitals/v1")
public class ModuleInfoController {
    @GetMapping("/module-info")
    @PreAuthorize("hasAuthority('hospital.view') or hasAuthority('platform.admin')")
    public ModuleInfoResponse moduleInfo() {
        return new ModuleInfoResponse("hospital-service", "Hospital campuses, buildings, floors, locations, rooms, wards, beds and facilities.",
                List.of("controller", "dto", "service", "mapper", "entity", "repository", "specification", "validation", "event"));
    }
}
