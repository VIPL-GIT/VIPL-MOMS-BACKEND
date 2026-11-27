package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.authz.EffectivePermissionResolver;
import com.tattvamedha.moms.common.authz.EffectiveAccess;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Effective permissions for resource servers (service tokens only). */
@RestController
public class InternalAuthzController {

    private final EffectivePermissionResolver resolver;

    public InternalAuthzController(EffectivePermissionResolver resolver) {
        this.resolver = resolver;
    }

    @GetMapping("/internal/authz/effective")
    @PreAuthorize("hasAuthority('internal.service')")
    public EffectiveAccess effective(@RequestParam UUID userId, @RequestParam(required = false) UUID hospitalId) {
        return resolver.load(userId, hospitalId);
    }
}
