package com.tattvamedha.moms.pharmacy.service;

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
 * Permanent deletion of a pharmacy store that is inactive and never held stock or dispensed. Its reorder policies
 * are configuration of the store only and are removed with it.
 */
@Service
@RequiredArgsConstructor
public class PharmacyStoreDeletionService {

    private final MasterDeletion deletion;
    private final ScopeResolver scopes;
    private final JdbcTemplate jdbc;

    @Transactional
    public void deleteStore(UUID id) {
        deletion.delete(scopes.hospitalScope(), "pharmacy_stores", "pharmacy store", "PharmacyStore", id, List.of(
                new Usage("SELECT EXISTS(SELECT 1 FROM medicine_batches WHERE store_id = ?)", "PHARMACY_STORE_HAS_STOCK",
                        "This store has held stock, so it cannot be deleted. Keep it inactive instead."),
                new Usage("SELECT EXISTS(SELECT 1 FROM dispensations WHERE store_id = ?)", "PHARMACY_STORE_IN_USE",
                        "Medicines have been dispensed from this store, so it cannot be deleted. Keep it inactive instead.")),
                () -> jdbc.update("DELETE FROM stock_policies WHERE store_id = ?", id));
    }
}
