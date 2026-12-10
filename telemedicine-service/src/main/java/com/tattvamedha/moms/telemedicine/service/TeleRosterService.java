package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.RosterRequest;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.RosterResponse;
import com.tattvamedha.moms.telemedicine.entity.TeleRosterEntry;
import com.tattvamedha.moms.telemedicine.repository.TeleRosterRepository;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The telemedicine duty roster of a hub: which specialist answers referrals for which specialty, and when. */
@Service
public class TeleRosterService {

    private final TeleRosterRepository roster;
    private final ScopeResolver scopes;
    private final ReferenceDataClient references;
    private final AuditPublisher audit;
    private final Clock clock;
    private final ZoneId zone;

    public TeleRosterService(TeleRosterRepository roster, ScopeResolver scopes, ReferenceDataClient references,
                             AuditPublisher audit, Clock clock,
                             @Value("${moms.hospital.default-zone:Asia/Kolkata}") String zone) {
        this.roster = roster;
        this.scopes = scopes;
        this.references = references;
        this.audit = audit;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
    }

    @Transactional(readOnly = true)
    public List<RosterResponse> list() {
        Scope scope = scopes.hospitalScope();
        return roster.findByTenantIdAndHospitalIdOrderBySpecialtyAscDayOfWeekAscStartTimeAsc(scope.tenantId(), scope.hospitalId())
                .stream().map(this::view).toList();
    }

    @Transactional
    public RosterResponse create(RosterRequest r) {
        Scope scope = scopes.hospitalScope();
        TeleRosterEntry e = new TeleRosterEntry();
        e.setTenantId(scope.tenantId());
        e.setHospitalId(scope.hospitalId());
        apply(scope, e, r);
        e = roster.saveAndFlush(e);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "TELE_ROSTER_ADDED", "TeleRosterEntry",
                e.getId(), null, "Telemedicine roster: " + e.getDoctorName() + " for " + e.getSpecialty());
        return view(e);
    }

    @Transactional
    public RosterResponse update(UUID id, RosterRequest r) {
        Scope scope = scopes.hospitalScope();
        TeleRosterEntry e = find(scope, id);
        apply(scope, e, r);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "TELE_ROSTER_UPDATED", "TeleRosterEntry",
                e.getId(), null, "Telemedicine roster updated: " + e.getDoctorName());
        return view(e);
    }

    @Transactional
    public void delete(UUID id) {
        Scope scope = scopes.hospitalScope();
        TeleRosterEntry e = find(scope, id);
        roster.delete(e);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "TELE_ROSTER_REMOVED", "TeleRosterEntry",
                e.getId(), null, "Telemedicine roster entry removed: " + e.getDoctorName());
    }

    private void apply(Scope scope, TeleRosterEntry e, RosterRequest r) {
        if (!r.endTime().isAfter(r.startTime())) {
            throw new BusinessRuleException("ROSTER_TIMES_INVALID", "The duty must end after it starts (same day).");
        }
        if (!r.doctorId().equals(e.getDoctorId())) {
            // The doctor must be an active clinician assigned to this hub; the name comes from their staff record.
            e.setDoctorName(references.clinician(scope, r.doctorId(), null, null).displayName());
            e.setDoctorId(r.doctorId());
        }
        e.setSpecialty(r.specialty());
        e.setDayOfWeek(r.dayOfWeek());
        e.setStartTime(r.startTime());
        e.setEndTime(r.endTime());
        e.setActive(r.active() == null || r.active());
    }

    private RosterResponse view(TeleRosterEntry e) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone));
        return RosterResponse.of(e, e.onDutyAt(now.getDayOfWeek(), now.toLocalTime()));
    }

    private TeleRosterEntry find(Scope scope, UUID id) {
        return roster.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Roster entry"));
    }
}
