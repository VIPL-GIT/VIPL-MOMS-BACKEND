package com.tattvamedha.moms.appointment.online;

import com.tattvamedha.moms.appointment.service.AppointmentService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps online-payment bookings consistent without relying on the patient's browser:
 * <ul>
 *   <li>a held booking whose payment succeeded at the gateway is confirmed (the patient may have closed the page);</li>
 *   <li>a held booking whose hold ran out is released, so the slot is free again;</li>
 *   <li>a paid booking that was cancelled is refunded (idempotent, retried until billing confirms).</li>
 * </ul>
 */
@Component
public class OnlinePaymentJob {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(OnlinePaymentJob.class);

    private final JdbcTemplate jdbc;
    private final AppointmentService appointments;
    private final OnlineBookingClients clients;
    private final boolean enabled;

    public OnlinePaymentJob(JdbcTemplate jdbc, AppointmentService appointments, OnlineBookingClients clients,
                            @Value("${moms.booking.payment-job-enabled:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.appointments = appointments;
        this.clients = clients;
        this.enabled = enabled;
    }


    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(fixedDelayString = "${moms.booking.payment-job-interval:PT30S}", initialDelayString = "PT20S")
    public void runOnSchedule() {
        if (jobLock == null) {
            run();
            return;
        }
        jobLock.runExclusive("appointment.online-payments", java.time.Duration.ofMinutes(5), java.time.Duration.ofSeconds(10), () -> run());
    }

    public void run() {
        if (!enabled) return;
        try {
            runOnce();
        } catch (RuntimeException ex) {
            log.warn("Online payment job pass failed: {}", ex.getMessage());
        }
    }

    /** One pass (also called by tests). Returns how many bookings changed. */
    public int runOnce() {
        int changed = 0;
        // 1. Held bookings with a payment in progress: confirm if paid, otherwise expire when the hold ran out.
        List<Map<String, Object>> held = jdbc.queryForList("""
                SELECT id, tenant_id, hospital_id, payment_intent_id, hold_expires_at < NOW() AS expired FROM appointments
                WHERE status = 'PENDING_PAYMENT' AND (payment_intent_id IS NOT NULL OR hold_expires_at < NOW())
                ORDER BY hold_expires_at LIMIT 200""");
        for (Map<String, Object> h : held) {
            UUID id = (UUID) h.get("id");
            UUID intentId = (UUID) h.get("payment_intent_id");
            try {
                if (intentId != null) {
                    Map<String, Object> intent = clients.intent((UUID) h.get("tenant_id"), (UUID) h.get("hospital_id"), intentId);
                    if ("SUCCEEDED".equals(intent.get("status"))) {
                        appointments.paymentSucceeded(id, intentId, (String) intent.get("reference"));
                        changed++;
                        continue;
                    }
                }
                if (Boolean.TRUE.equals(h.get("expired")) && appointments.expireHold(id)) changed++;
            } catch (RuntimeException ex) {
                log.warn("Could not settle held booking id={}: {}", id, ex.getMessage());
            }
        }
        // 2. Refunds owed for cancelled paid bookings.
        List<Map<String, Object>> owed = jdbc.queryForList("""
                SELECT id, tenant_id, hospital_id, payment_intent_id FROM appointments
                WHERE payment_status = 'REFUND_PENDING' AND payment_intent_id IS NOT NULL LIMIT 200""");
        for (Map<String, Object> o : owed) {
            UUID id = (UUID) o.get("id");
            try {
                Map<String, Object> r = clients.refund((UUID) o.get("tenant_id"), (UUID) o.get("hospital_id"), (UUID) o.get("payment_intent_id"),
                        "Appointment cancelled");
                if ("REFUNDED".equals(r.get("status"))) {
                    appointments.refundRecorded(id, (String) r.get("refundReference"));
                    changed++;
                }
            } catch (RuntimeException ex) {
                log.warn("Refund not yet recorded appointmentId={}: {}", id, ex.getMessage());
            }
        }
        return changed;
    }
}
