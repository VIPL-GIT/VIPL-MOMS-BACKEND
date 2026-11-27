package com.tattvamedha.moms.administration.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.administration.entity.enums.StaffType;
import org.junit.jupiter.api.Test;

class StaffAccessTemplateCatalogTest {

    private final StaffAccessTemplateCatalog catalog = new StaffAccessTemplateCatalog();

    @Test
    void doctorTemplateContainsClinicalModules() {
        var template = catalog.template(StaffType.DOCTOR);
        assertThat(template.recommendedRoleCode()).isEqualTo("DOCTOR");
        assertThat(template.modulePermissions())
                .extracting(permission -> permission.moduleCode())
                .contains("APPOINTMENTS", "TREATMENTS", "RECORDS");
    }

    @Test
    void writePermissionProducesReadAndWriteAuthorities() {
        var permission = catalog.permission("ADMINISTRATION", true, true, true, false, false, false);
        assertThat(permission.authorities())
                .contains("administration.read", "administration.create", "administration.update");
    }
}
