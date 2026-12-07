package com.tattvamedha.moms.common.scheduling;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Provides {@link ClusterJobLock} to every service (scale update, 6 Dec 2026). */
@AutoConfiguration
@ConditionalOnClass(JdbcTemplate.class)
public class ClusterJobLockAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ClusterJobLock clusterJobLock(ObjectProvider<JdbcTemplate> jdbc, ObjectProvider<PlatformTransactionManager> tx) {
        return new ClusterJobLock(jdbc::getIfUnique, () -> {
            PlatformTransactionManager manager = tx.getIfUnique();
            return manager == null ? null : new TransactionTemplate(manager);
        }, ClusterJobLock.defaultOwner());
    }
}
