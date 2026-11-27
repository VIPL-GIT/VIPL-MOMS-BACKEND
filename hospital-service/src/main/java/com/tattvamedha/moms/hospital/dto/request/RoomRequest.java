package com.tattvamedha.moms.hospital.dto.request;
import com.tattvamedha.moms.hospital.entity.enums.RoomType;import jakarta.validation.constraints.*;import java.util.UUID;
public record RoomRequest(UUID wingId,UUID departmentId,@NotBlank @Size(max=50)String roomNumber,@Size(max=150)String roomName,
 @NotNull RoomType roomType,@PositiveOrZero Integer maximumOccupancy){}