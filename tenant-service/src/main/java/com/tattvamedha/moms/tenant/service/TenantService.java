package com.tattvamedha.moms.tenant.service;
import com.tattvamedha.moms.tenant.dto.request.*;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import com.tattvamedha.moms.tenant.security.CurrentActor;
import java.util.UUID;
import org.springframework.data.domain.*;
public interface TenantService {
 TenantResponse create(CreateTenantRequest request, CurrentActor actor);
 Page<TenantResponse> list(String search, TenantStatus status, Pageable pageable, CurrentActor actor);
 TenantResponse get(UUID tenantId, CurrentActor actor);
 TenantResponse update(UUID tenantId, UpdateTenantRequest request, CurrentActor actor);
 TenantResponse changeStatus(UUID tenantId, ChangeTenantStatusRequest request, CurrentActor actor);
 com.tattvamedha.moms.common.api.PageResponse<TenantStatusHistoryResponse> history(UUID tenantId, int page, int size, CurrentActor actor);
 com.tattvamedha.moms.common.api.PageResponse<TenantAuditResponse> audit(UUID tenantId, int page, int size, CurrentActor actor);
}
