package com.tattvamedha.moms.department;

import com.tattvamedha.moms.department.controller.ModuleInfoController;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ModuleInfoControllerTest {
    @Test void exposesModuleIdentity() {
        var response = new ModuleInfoController().moduleInfo();
        assertThat(response.service()).isEqualTo("department-service");
        assertThat(response.developmentLayers()).contains("dto", "mapper", "repository");
    }
}
