package com.tattvamedha.moms.treatment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.treatment.client.CareTeamClient;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Phase 25 test helper: admission-service is not running in treatment ITs. Tests written before care teams existed
 * treat every doctor as the attending doctor of an open admission (their behaviour is unchanged by Phase 25).
 */
final class CareTeamStub {

    private CareTeamStub() {
    }

    static void everyoneOnTheTeam(CareTeamClient careTeam, JdbcTemplate jdbc) {
        when(careTeam.access(any(), any(), any())).thenAnswer(inv -> {
            UUID admission = inv.getArgument(1);
            UUID staff = inv.getArgument(2);
            List<UUID> patients = jdbc.queryForList("select patient_id from encounters where admission_id = ? limit 1", UUID.class, admission);
            return new CareTeamClient.Access(admission, patients.isEmpty() ? null : patients.get(0), "IPD-TEST", "ADMITTED", true, staff,
                    "Dr. Test", null, UUID.randomUUID(), "Test Ward", "B-1", staff != null, staff == null ? List.of() : List.of("ATTENDING"));
        });
    }
}
