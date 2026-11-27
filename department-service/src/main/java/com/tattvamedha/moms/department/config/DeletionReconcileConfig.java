package com.tattvamedha.moms.department.config;

import com.tattvamedha.moms.common.persistence.DeletionReconciler;
import com.tattvamedha.moms.department.integration.DepartmentReferenceClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Re-checks permanently deleted departments for late references (see {@link DeletionReconciler}). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "moms.department.deletion", name = "reconcile-enabled", havingValue = "true", matchIfMissing = true)
public class DeletionReconcileConfig {

    @Bean
    DeletionReconciler departmentDeletionReconciler(JdbcTemplate jdbc, DepartmentReferenceClient references) {
        return new DeletionReconciler(jdbc, (remote, id, tenantId, hospitalId) ->
                references.references(remote.service(), id, tenantId, hospitalId));
    }
}
