package com.tattvamedha.moms.tenant;

import com.tattvamedha.moms.tenant.controller.ModuleInfoController;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ModuleInfoControllerTest {
    @Test void exposesModuleIdentity() {
        var response = new ModuleInfoController().moduleInfo();
        assertThat(response.service()).isEqualTo("tenant-service");
        assertThat(response.developmentLayers()).contains("dto", "mapper", "repository");
    }
}
