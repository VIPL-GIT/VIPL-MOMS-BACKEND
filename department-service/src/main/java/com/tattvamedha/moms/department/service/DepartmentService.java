package com.tattvamedha.moms.department.service;

import com.tattvamedha.moms.department.dto.request.*;
import com.tattvamedha.moms.department.dto.response.*;
import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import com.tattvamedha.moms.department.security.CurrentActor;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface DepartmentService {
    DepartmentResponse create(CreateDepartmentRequest request, CurrentActor actor);
    Page<DepartmentResponse> list(UUID tenantId, UUID hospitalId, UUID parentDepartmentId, DepartmentType type, DepartmentStatus status, String search, Pageable pageable, CurrentActor actor);
    DepartmentResponse get(UUID id, CurrentActor actor);
    DepartmentResponse update(UUID id, UpdateDepartmentRequest request, CurrentActor actor);
    DepartmentResponse changeStatus(UUID id, ChangeDepartmentStatusRequest request, CurrentActor actor);
    List<DepartmentHeadAssignmentResponse> headAssignments(UUID id, CurrentActor actor);
    DepartmentHeadAssignmentResponse assignHead(UUID id, AssignDepartmentHeadRequest request, CurrentActor actor);
    void clearHead(UUID id, CurrentActor actor);
    List<DepartmentSpecialtyResponse> specialties(UUID id, CurrentActor actor);
    DepartmentSpecialtyResponse addSpecialty(UUID id, DepartmentSpecialtyRequest request, CurrentActor actor);
    void removeSpecialty(UUID id, UUID specialtyId, CurrentActor actor);
    List<DepartmentServiceMappingResponse> serviceMappings(UUID id, CurrentActor actor);
    DepartmentServiceMappingResponse addServiceMapping(UUID id, DepartmentServiceMappingRequest request, CurrentActor actor);
    void removeServiceMapping(UUID id, UUID mappingId, CurrentActor actor);
    List<DepartmentLocationMappingResponse> locationMappings(UUID id, CurrentActor actor);
    DepartmentLocationMappingResponse addLocationMapping(UUID id, DepartmentLocationMappingRequest request, CurrentActor actor);
    void removeLocationMapping(UUID id, UUID mappingId, CurrentActor actor);
    com.tattvamedha.moms.common.api.PageResponse<DepartmentStatusHistoryResponse> history(UUID id, int page, int size, CurrentActor actor);
    com.tattvamedha.moms.common.api.PageResponse<DepartmentAuditResponse> audit(UUID id, int page, int size, CurrentActor actor);
}
