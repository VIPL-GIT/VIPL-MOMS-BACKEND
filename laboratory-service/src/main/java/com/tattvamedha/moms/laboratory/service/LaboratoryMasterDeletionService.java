package com.tattvamedha.moms.laboratory.service;

import com.tattvamedha.moms.common.persistence.MasterDeletion;
import com.tattvamedha.moms.common.persistence.MasterDeletion.Usage;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Permanent deletion of laboratory tests and parameters that are inactive and were never used. */
@Service
@RequiredArgsConstructor
public class LaboratoryMasterDeletionService {

    private final MasterDeletion deletion;
    private final ScopeResolver scopes;

    @Transactional
    public void deleteTest(UUID id) {
        deletion.delete(scopes.hospitalScope(), "lab_test_definitions", "laboratory test", "LabTestDefinition", id, List.of(
                new Usage("SELECT EXISTS(SELECT 1 FROM lab_orders WHERE test_definition_id = ?)", "LAB_TEST_IN_USE",
                        "This test has been ordered, so it cannot be deleted. Keep it inactive instead."),
                new Usage("SELECT EXISTS(SELECT 1 FROM lab_test_parameters WHERE test_definition_id = ?)", "LAB_TEST_HAS_PARAMETERS",
                        "This test still has parameters. Delete its parameters first, or keep the test inactive.")));
    }

    @Transactional
    public void deleteParameter(UUID id) {
        deletion.delete(scopes.hospitalScope(), "lab_test_parameters", "laboratory parameter", "LabTestParameter", id, List.of(
                new Usage("SELECT EXISTS(SELECT 1 FROM lab_results WHERE parameter_id = ?)", "LAB_PARAMETER_IN_USE",
                        "Results have been recorded for this parameter, so it cannot be deleted. Keep it inactive instead.")));
    }
}
