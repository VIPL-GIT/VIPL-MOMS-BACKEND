package com.tattvamedha.moms.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.exception.ResourceInUseException;
import com.tattvamedha.moms.common.reference.ReferenceChecker;
import com.tattvamedha.moms.common.reference.ReferenceChecker.Remote;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DeletionGuardTest {

    final ReferenceChecker checker = mock(ReferenceChecker.class);
    final DeletionGuard guard = new DeletionGuard(checker, Duration.ofSeconds(60));
    final UUID id = UUID.randomUUID();

    @Test
    void activeRecordsMustBeDeactivatedFirst() {
        assertThatThrownBy(() -> guard.requireInactive("supplier", true, Instant.now().minusSeconds(3600), id))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Deactivate this supplier before deleting it permanently.");
    }

    @Test
    void recentlyChangedRecordsWaitForTheQuietPeriod() {
        assertThatThrownBy(() -> guard.requireInactive("supplier", false, Instant.now().minusSeconds(5), id))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((MomsException) e).getCode()).isEqualTo("RECENTLY_CHANGED"));
        assertThatCode(() -> guard.requireInactive("supplier", false, Instant.now().minusSeconds(61), id)).doesNotThrowAnyException();
        assertThatCode(() -> new DeletionGuard(checker, Duration.ZERO).requireInactive("supplier", false, Instant.now(), id))
                .doesNotThrowAnyException();
    }

    @Test
    void anyServiceStillUsingTheRecordBlocksWithA409AndItsUsage() {
        Remote billing = new Remote("billing-service", "healthcare-service", "patient charges");
        Remote lab = new Remote("laboratory-service", "healthcare-service", "laboratory tests or orders");
        when(checker.count(eq(billing), eq(id), any(), any())).thenReturn(0L);
        when(checker.count(eq(lab), eq(id), any(), any())).thenReturn(2L);
        assertThatThrownBy(() -> guard.requireUnusedElsewhere("healthcare service", id, null, null, List.of(billing, lab)))
                .isInstanceOf(ResourceInUseException.class)
                .hasMessage("This healthcare service cannot be deleted because it is used in laboratory tests or orders. Keep it deactivated instead.")
                .satisfies(e -> assertThat(((MomsException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void anUnreachableServiceFailsClosed() {
        Remote billing = new Remote("billing-service", "healthcare-service", "patient charges");
        when(checker.count(any(), any(), any(), any())).thenThrow(new ExternalServiceException("Billing service could not confirm..."));
        assertThatThrownBy(() -> guard.requireUnusedElsewhere("healthcare service", id, null, null, List.of(billing)))
                .isInstanceOf(ExternalServiceException.class);
    }
}
