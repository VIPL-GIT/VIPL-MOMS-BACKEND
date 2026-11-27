package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.common.persistence.MasterDeletion;
import com.tattvamedha.moms.common.persistence.MasterDeletion.Usage;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Permanent deletion of a ward that is inactive and never had a patient. Its bed mappings, none of which can have
 * been occupied, are removed with it; the physical beds themselves belong to the hospital facility and are kept.
 */
@Service
@RequiredArgsConstructor
public class WardDeletionService {

    private final MasterDeletion deletion;
    private final ScopeResolver scopes;
    private final JdbcTemplate jdbc;

    @Transactional
    public void deleteWard(UUID id) {
        deletion.delete(scopes.hospitalScope(), "wards", "ward", "Ward", id, List.of(
                new Usage("SELECT EXISTS(SELECT 1 FROM admissions WHERE ward_id = ?)", "WARD_IN_USE",
                        "Patients have been admitted to this ward, so it cannot be deleted. Keep it inactive instead."),
                new Usage("SELECT EXISTS(SELECT 1 FROM ward_beds b WHERE b.ward_id = ? AND ("
                        + "EXISTS(SELECT 1 FROM bed_occupancies o WHERE o.ward_bed_id = b.id)"
                        + " OR EXISTS(SELECT 1 FROM admissions a WHERE a.current_bed_id = b.id)))", "WARD_BEDS_IN_USE",
                        "Beds of this ward have been occupied, so it cannot be deleted. Keep it inactive instead.")),
                () -> jdbc.update("DELETE FROM ward_beds WHERE ward_id = ?", id));
    }
}
