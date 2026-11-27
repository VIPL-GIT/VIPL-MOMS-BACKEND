package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.ModuleInfoResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications/v1")
public class ModuleInfoController {
    @GetMapping("/module-info")
    public ModuleInfoResponse moduleInfo() {
        return new ModuleInfoResponse(
                "notification-service",
                "Template-based email, SMS and WhatsApp delivery for MOMS",
                List.of("EMAIL", "SMS", "WHATSAPP", "IN_APP"),
                List.of("controller", "dto", "mapper", "service", "provider", "entity",
                        "repository", "scheduler", "exception", "util"));
    }
}
