package com.tattvamedha.moms.administration;

import com.tattvamedha.moms.administration.controller.ModuleInfoController;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ModuleInfoControllerTest {
    @Test void exposesModuleIdentity() {
        var response = new ModuleInfoController().moduleInfo();
        assertThat(response.service()).isEqualTo("administration-service");
        assertThat(response.developmentLayers()).contains("dto", "mapper", "repository");
    }
}
