package com.tattvamedha.moms.hospital;

import com.tattvamedha.moms.hospital.controller.ModuleInfoController;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ModuleInfoControllerTest {
    @Test void exposesModuleIdentity() {
        var response = new ModuleInfoController().moduleInfo();
        assertThat(response.service()).isEqualTo("hospital-service");
        assertThat(response.developmentLayers()).contains("dto", "mapper", "repository");
    }
}
