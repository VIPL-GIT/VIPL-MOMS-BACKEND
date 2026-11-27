package com.tattvamedha.moms.appointment.dto;

import com.tattvamedha.moms.appointment.entity.enums.AppointmentPriority;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.VisitType;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Workflow request/response contracts for appointment booking and the OPD queue. */
public final class AppointmentDtos {

    private AppointmentDtos() {
    }

    public record BookAppointmentRequest(
            @NotNull(message = "Patient is required") UUID patientId,
            @NotNull(message = "Doctor schedule is required") UUID scheduleId,
            @NotNull(message = "Appointment date is required")
            @FutureOrPresent(message = "Appointment date cannot be in the past") LocalDate appointmentDate,
            @NotNull(message = "Slot start time is required") LocalTime startTime,
            @NotNull(message = "Visit type is required") VisitType visitType,
            @NotNull(message = "Booking source is required") BookingSource bookingSource,
            AppointmentPriority priority,
            @Size(max = 500, message = "Reason must be at most 500 characters") String reasonForVisit) {
    }

    public record CancelAppointmentRequest(
            @NotBlank(message = "Cancellation reason is required")
            @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
    }

    public record RescheduleAppointmentRequest(
            @NotNull(message = "Doctor schedule is required") UUID scheduleId,
            @NotNull(message = "New date is required")
            @FutureOrPresent(message = "New date cannot be in the past") LocalDate appointmentDate,
            @NotNull(message = "New slot start time is required") LocalTime startTime,
            @NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    /** Sent by treatment-service when an encounter is opened/closed for an appointment. */
    public record EncounterLinkEvent(
            @NotNull UUID appointmentId,
            @NotNull UUID encounterId) {
    }

    public record Slot(LocalTime startTime, LocalTime endTime, int capacity, int booked, int available, boolean bookable,
                       String unavailableReason) {
    }

    public record Availability(UUID scheduleId, UUID doctorId, String doctorName, UUID departmentId, LocalDate date,
                               String location, int slotMinutes, List<Slot> slots, UUID roomId) {
    }

    public record AvailableDoctor(UUID doctorId, String doctorName, UUID departmentId, List<String> days) {
    }

    /**
     * Sent by the patient service when a patient's name or mobile number is corrected. Appointments keep a copy of
     * these for fast lists and search, so the copy is refreshed here.
     */
    public record PatientDetailsChangedEvent(@NotNull UUID patientId, @NotBlank String fullName, String uhid, String mobile) {
    }
}
