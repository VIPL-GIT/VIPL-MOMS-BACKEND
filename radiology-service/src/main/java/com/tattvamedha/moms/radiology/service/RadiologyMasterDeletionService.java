package com.tattvamedha.moms.radiology.service;

import com.tattvamedha.moms.common.persistence.MasterDeletion;
import com.tattvamedha.moms.common.persistence.MasterDeletion.Usage;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Permanent deletion of imaging examinations that are inactive and were never ordered. */
@Service
@RequiredArgsConstructor
public class RadiologyMasterDeletionService {

    private final MasterDeletion deletion;
    private final ScopeResolver scopes;

    @Transactional
    public void deleteExamination(UUID id) {
        deletion.delete(scopes.hospitalScope(), "imaging_examinations", "imaging examination", "ImagingExamination", id, List.of(
                new Usage("SELECT EXISTS(SELECT 1 FROM imaging_orders WHERE examination_id = ?)", "IMAGING_EXAMINATION_IN_USE",
                        "This examination has been ordered, so it cannot be deleted. Keep it inactive instead.")));
    }
}
