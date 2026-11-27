package com.tattvamedha.moms.laboratory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import com.tattvamedha.moms.laboratory.entity.enums.ResultFlag;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Phase 20: one-sided reference limits print on the report and still flag results. */
class ReferenceRangeTest {

    private static LabTestParameter p(String low, String high, String text) {
        LabTestParameter p = new LabTestParameter();
        p.setReferenceLow(low == null ? null : new BigDecimal(low));
        p.setReferenceHigh(high == null ? null : new BigDecimal(high));
        p.setReferenceText(text);
        return p;
    }

    @Test
    void rangesPrintBothSidesOneSideAndTheNote() {
        assertThat(LabWorkflowServiceImpl.referenceRange(p("12.0", "16.00", null))).isEqualTo("12 - 16");
        assertThat(LabWorkflowServiceImpl.referenceRange(p("40", null, null))).isEqualTo("≥ 40");
        assertThat(LabWorkflowServiceImpl.referenceRange(p(null, "200", null))).isEqualTo("≤ 200");
        assertThat(LabWorkflowServiceImpl.referenceRange(p("4", "11", "Synthetic"))).isEqualTo("4 - 11 (Synthetic)");
        assertThat(LabWorkflowServiceImpl.referenceRange(p(null, null, "Expected: Nil"))).isEqualTo("Expected: Nil");
        assertThat(LabWorkflowServiceImpl.referenceRange(p(null, null, null))).isNull();
        assertThat(LabWorkflowServiceImpl.referenceRange(p("1", "2", "x".repeat(200)))).hasSize(200);
    }

    @Test
    void oneSidedLimitsFlag() {
        assertThat(LabWorkflowServiceImpl.flag(p("40", null, null), new BigDecimal("35"))).isEqualTo(ResultFlag.LOW);
        assertThat(LabWorkflowServiceImpl.flag(p(null, "200", null), new BigDecimal("240"))).isEqualTo(ResultFlag.HIGH);
        assertThat(LabWorkflowServiceImpl.flag(p(null, "200", null), new BigDecimal("150"))).isEqualTo(ResultFlag.NORMAL);
    }
}
