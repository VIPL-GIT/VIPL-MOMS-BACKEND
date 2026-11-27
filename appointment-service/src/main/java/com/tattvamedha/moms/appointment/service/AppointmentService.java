package com.tattvamedha.moms.appointment.service;

import com.tattvamedha.moms.appointment.dto.AppointmentDtos.Availability;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.AvailableDoctor;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.BookAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.CancelAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.EncounterLinkEvent;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.RescheduleAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.response.AppointmentResponse;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.common.api.PageResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** OPD appointment lifecycle (Flow D). */
public interface AppointmentService {

    List<AvailableDoctor> availableDoctors(UUID departmentId, LocalDate date);

    List<Availability> availability(UUID doctorId, LocalDate date);

    AppointmentResponse book(BookAppointmentRequest request);

    AppointmentResponse get(UUID id);

    PageResponse<AppointmentResponse> list(LocalDate date, UUID doctorId, UUID departmentId, UUID patientId,
                                           AppointmentStatus status, String q, int page, int size, String sort);

    AppointmentResponse checkIn(UUID id);

    AppointmentResponse startConsultation(UUID id);

    AppointmentResponse complete(UUID id);

    AppointmentResponse cancel(UUID id, CancelAppointmentRequest request);

    AppointmentResponse markNoShow(UUID id);

    AppointmentResponse reschedule(UUID id, RescheduleAppointmentRequest request);

    List<AppointmentResponse> queue(UUID doctorId, LocalDate date);

    void encounterStarted(EncounterLinkEvent event, String idempotencyKey);

    /** Refreshes the patient details stored on the patient's appointments; returns how many changed. */
    int patientDetailsChanged(com.tattvamedha.moms.appointment.dto.AppointmentDtos.PatientDetailsChangedEvent event);

    void encounterCompleted(EncounterLinkEvent event, String idempotencyKey);
}
