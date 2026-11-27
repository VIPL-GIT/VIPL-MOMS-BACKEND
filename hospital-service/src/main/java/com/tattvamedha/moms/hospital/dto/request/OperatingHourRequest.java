package com.tattvamedha.moms.hospital.dto.request;
import jakarta.validation.constraints.*;import java.time.*;
public record OperatingHourRequest(@NotNull DayOfWeek dayOfWeek,LocalTime opensAt,LocalTime closesAt,boolean open24Hours,boolean closed){}