package com.tattvamedha.moms.telemedicine.client;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/** Reads appointments from appointment-service (the owner of booking, slots and the OPD queue). */
@Component
public class AppointmentClient {

    private static final String SERVICE = "appointment-service";
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    private final InternalServiceClient client;

    public AppointmentClient(InternalServiceClient client) {
        this.client = client;
    }

    /** The fields of an appointment that a teleconsultation needs. */
    public record AppointmentView(UUID id, UUID tenantId, UUID hospitalId, String appointmentNumber, UUID patientId,
                                  String patientName, String patientUhid, String patientMobile, UUID doctorId,
                                  String doctorName, UUID departmentId, LocalDate appointmentDate, LocalTime startTime,
                                  LocalTime endTime, String visitType, String status) {
    }

    @SuppressWarnings("unchecked")
    public AppointmentView get(UUID tenantId, UUID hospitalId, UUID appointmentId) {
        Map<String, Object> body = client.getOptional(SERVICE, "/api/v1/appointments/appointments/" + appointmentId,
                tenantId, hospitalId, MAP).orElseThrow(() -> new ResourceNotFoundException("Appointment"));
        Object data = body.get("data");
        if (!(data instanceof Map<?, ?>)) {
            throw new ResourceNotFoundException("Appointment");
        }
        Map<String, Object> a = (Map<String, Object>) data;
        return new AppointmentView(uuid(a.get("id")), uuid(a.get("tenantId")), uuid(a.get("hospitalId")),
                text(a.get("appointmentNumber")), uuid(a.get("patientId")), text(a.get("patientName")),
                text(a.get("patientUhid")), text(a.get("patientMobile")), uuid(a.get("doctorId")),
                text(a.get("doctorName")), uuid(a.get("departmentId")), date(a.get("appointmentDate")),
                time(a.get("startTime")), time(a.get("endTime")), text(a.get("visitType")), text(a.get("status")));
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    private static UUID uuid(Object o) {
        return o == null ? null : UUID.fromString(o.toString());
    }

    private static LocalDate date(Object o) {
        return o == null ? null : LocalDate.parse(o.toString());
    }

    private static LocalTime time(Object o) {
        return o == null ? null : LocalTime.parse(o.toString());
    }
}
