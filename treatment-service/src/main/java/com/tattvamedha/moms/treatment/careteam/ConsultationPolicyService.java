package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.entity.ConsultationPolicy;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.repository.ConsultationPolicyRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Phase 25: the hospital's consultation policy (defaults when none is saved; no response target is invented). */
@Service
@RequiredArgsConstructor
public class ConsultationPolicyService {

    private final ConsultationPolicyRepository policies;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    public record Policy(String consultantOrderMode, int followUpAccessHours, Integer routineResponseMinutes,
                         Integer urgentResponseMinutes, Integer statResponseMinutes, int duplicateWindowHours, boolean saved) {

        /** When the specialist should respond, only if the hospital configured a target for this priority. */
        public Instant target(OrderPriority priority, Instant from) {
            Integer m = switch (priority == null ? OrderPriority.ROUTINE : priority) {
                case ROUTINE -> routineResponseMinutes;
                case URGENT -> urgentResponseMinutes;
                case STAT -> statResponseMinutes;
            };
            return m == null ? null : from.plus(Duration.ofMinutes(m));
        }

        public boolean recommendOnly() {
            return "RECOMMEND".equals(consultantOrderMode);
        }
    }

    @Transactional(readOnly = true)
    public Policy effective(UUID tenantId, UUID hospitalId) {
        return policies.findByTenantIdAndHospitalId(tenantId, hospitalId).map(ConsultationPolicyService::view)
                .orElse(new Policy("DIRECT", 48, null, null, null, 24, false));
    }

    @Transactional(readOnly = true)
    public Policy current() {
        Scope scope = scopes.hospitalScope();
        return effective(scope.tenantId(), scope.hospitalId());
    }

    @Transactional
    public Policy update(Policy in) {
        Scope scope = scopes.hospitalScope();
        if (in == null || !("DIRECT".equals(in.consultantOrderMode()) || "RECOMMEND".equals(in.consultantOrderMode()))) {
            throw new BusinessRuleException("POLICY_INVALID", "Choose whether consultants order directly or only recommend.");
        }
        if (in.followUpAccessHours() < 0 || in.followUpAccessHours() > 336 || in.duplicateWindowHours() < 0 || in.duplicateWindowHours() > 720
                || bad(in.routineResponseMinutes()) || bad(in.urgentResponseMinutes()) || bad(in.statResponseMinutes())) {
            throw new BusinessRuleException("POLICY_INVALID", "Check the numbers: follow-up 0-336 h, repeat-test window 0-720 h, targets above 0.");
        }
        ConsultationPolicy p = policies.findByTenantIdAndHospitalId(scope.tenantId(), scope.hospitalId()).orElseGet(() -> {
            ConsultationPolicy n = new ConsultationPolicy();
            n.setTenantId(scope.tenantId());
            n.setHospitalId(scope.hospitalId());
            return n;
        });
        p.setConsultantOrderMode(in.consultantOrderMode());
        p.setFollowUpAccessHours(in.followUpAccessHours());
        p.setRoutineResponseMinutes(in.routineResponseMinutes());
        p.setUrgentResponseMinutes(in.urgentResponseMinutes());
        p.setStatResponseMinutes(in.statResponseMinutes());
        p.setDuplicateWindowHours(in.duplicateWindowHours());
        policies.saveAndFlush(p);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CONSULTATION_POLICY_UPDATED", "ConsultationPolicy",
                p.getId(), null, p.getConsultantOrderMode());
        return view(p);
    }

    private static boolean bad(Integer m) {
        return m != null && (m <= 0 || m > 10080);
    }

    private static Policy view(ConsultationPolicy p) {
        return new Policy(p.getConsultantOrderMode(), p.getFollowUpAccessHours(), p.getRoutineResponseMinutes(),
                p.getUrgentResponseMinutes(), p.getStatResponseMinutes(), p.getDuplicateWindowHours(), true);
    }
}
