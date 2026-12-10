package com.tattvamedha.moms.telemedicine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.telemedicine.entity.TeleFacility;
import com.tattvamedha.moms.telemedicine.entity.enums.FacilityLevel;
import com.tattvamedha.moms.telemedicine.repository.TeleFacilityRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NetworkRulesTest {

    private final UUID tenant = UUID.randomUUID();
    private final Map<UUID, TeleFacility> stored = new HashMap<>();
    private TeleNetworkService service;

    @BeforeEach
    void setUp() {
        TeleFacilityRepository repo = mock(TeleFacilityRepository.class);
        when(repo.findByTenantIdAndHospitalId(eq(tenant), any())).thenAnswer(i -> Optional.ofNullable(stored.get(i.getArgument(1, UUID.class))));
        service = new TeleNetworkService(repo, null, null);
    }

    private TeleFacility add(FacilityLevel level, TeleFacility parent) {
        TeleFacility f = new TeleFacility();
        f.setTenantId(tenant);
        f.setHospitalId(UUID.randomUUID());
        f.setHospitalName(level.name());
        f.setFacilityLevel(level);
        f.setHub(TeleNetworkService.defaultHub(level));
        f.setParentHospitalId(parent == null ? null : parent.getHospitalId());
        stored.put(f.getHospitalId(), f);
        return f;
    }

    @Test
    void phcMayEscalateToDistrictHospitalOrMedicalCollege() {
        TeleFacility mc = add(FacilityLevel.MEDICAL_COLLEGE, null);
        TeleFacility dh = add(FacilityLevel.DISTRICT_HOSPITAL, mc);
        assertThatCode(() -> service.validateParent(UUID.randomUUID(), FacilityLevel.PHC, dh, tenant)).doesNotThrowAnyException();
        assertThatCode(() -> service.validateParent(UUID.randomUUID(), FacilityLevel.PHC, mc, tenant)).doesNotThrowAnyException();
    }

    @Test
    void hubMustBeHigherLevelAndActuallyAHub() {
        TeleFacility dh = add(FacilityLevel.DISTRICT_HOSPITAL, null);
        assertThatThrownBy(() -> service.validateParent(UUID.randomUUID(), FacilityLevel.MEDICAL_COLLEGE, dh, tenant))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("higher-level");
        TeleFacility phc = add(FacilityLevel.PHC, dh);
        assertThatThrownBy(() -> service.validateParent(UUID.randomUUID(), FacilityLevel.AAM_SHC, phc, tenant))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("not an active hub");
    }

    @Test
    void loopsAreRefused() {
        TeleFacility a = add(FacilityLevel.OTHER, null);
        TeleFacility b = add(FacilityLevel.OTHER, a);
        a.setHub(true);
        b.setHub(true);
        a.setParentHospitalId(b.getHospitalId());
        assertThatThrownBy(() -> service.validateParent(UUID.randomUUID(), FacilityLevel.OTHER, b, tenant))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("loop");
        assertThatThrownBy(() -> service.validateParent(a.getHospitalId(), FacilityLevel.OTHER, a, tenant))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void defaultHubsAreTheReferralLevels() {
        assertThat(TeleNetworkService.defaultHub(FacilityLevel.MEDICAL_COLLEGE)).isTrue();
        assertThat(TeleNetworkService.defaultHub(FacilityLevel.DISTRICT_HOSPITAL)).isTrue();
        assertThat(TeleNetworkService.defaultHub(FacilityLevel.PHC)).isFalse();
    }
}
