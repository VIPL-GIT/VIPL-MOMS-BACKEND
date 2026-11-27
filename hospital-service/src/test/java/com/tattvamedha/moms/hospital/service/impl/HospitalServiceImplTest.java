package com.tattvamedha.moms.hospital.service.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.hospital.integration.tenant.TenantDirectoryClient;
import com.tattvamedha.moms.hospital.mapper.HospitalMapper;
import com.tattvamedha.moms.hospital.repository.HospitalAuditLogRepository;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.repository.HospitalStatusHistoryRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import com.tattvamedha.moms.hospital.service.HospitalAuditService;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

class HospitalServiceImplTest {

    @Test
    void primeAdminMayListWithoutTenantId() {
        HospitalRepository hospitals = mock(HospitalRepository.class);
        HospitalMapper mapper = mock(HospitalMapper.class);
        var pageable = PageRequest.of(0, 5);

        when(hospitals.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(Page.empty(pageable));

        HospitalServiceImpl service = new HospitalServiceImpl(
                hospitals,
                mock(HospitalStatusHistoryRepository.class),
                mock(HospitalAuditLogRepository.class),
                mapper,
                new HospitalAccessGuard(),
                mock(HospitalAuditService.class),
                mock(TenantDirectoryClient.class)
        );

        CurrentActor prime = new CurrentActor(
                UUID.randomUUID(),
                null,
                null,
                true,
                Set.of("hospital.read")
        );

        assertDoesNotThrow(() -> service.list(null, null, null, pageable, prime));
    }
}
