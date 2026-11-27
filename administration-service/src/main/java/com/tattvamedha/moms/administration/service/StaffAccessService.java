package com.tattvamedha.moms.administration.service;

import com.tattvamedha.moms.administration.dto.request.ModulePermissionRequest;
import com.tattvamedha.moms.administration.dto.request.ProvisionStaffAccessRequest;
import com.tattvamedha.moms.administration.dto.request.StaffAccessRequest;
import com.tattvamedha.moms.administration.dto.response.ModulePermissionResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessTemplateResponse;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import com.tattvamedha.moms.administration.security.CurrentActor;
import java.util.List;
import java.util.UUID;

public interface StaffAccessService {
    StaffAccessResponse get(UUID staffId, CurrentActor actor);
    StaffAccessResponse save(UUID staffId, StaffAccessRequest request, CurrentActor actor);
    StaffAccessResponse applyTemplate(UUID staffId, CurrentActor actor);
    StaffAccessResponse provision(UUID staffId, ProvisionStaffAccessRequest request, CurrentActor actor);
    StaffAccessResponse suspend(UUID staffId, CurrentActor actor);
    StaffAccessResponse revoke(UUID staffId, CurrentActor actor);

    List<ModulePermissionResponse> modulePermissions(UUID staffId, CurrentActor actor);
    ModulePermissionResponse modulePermission(UUID staffId, String moduleCode, CurrentActor actor);
    StaffAccessResponse createModulePermission(UUID staffId, ModulePermissionRequest request, CurrentActor actor);
    StaffAccessResponse updateModulePermission(UUID staffId, String moduleCode, ModulePermissionRequest request, CurrentActor actor);
    StaffAccessResponse deleteModulePermission(UUID staffId, String moduleCode, CurrentActor actor);

    List<StaffAccessTemplateResponse> templates(CurrentActor actor);
    StaffAccessTemplateResponse template(StaffType staffType, CurrentActor actor);
    void handleEmploymentStatus(UUID staffId, StaffStatus status, UUID actorId);
}
