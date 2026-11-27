package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.ReplaceStaffAuthoritiesRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAuthorityGrantRequest;
import com.tattvamedha.moms.auth.dto.response.StaffAuthorityGrantResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.List;
import java.util.UUID;

/** CRUD contract for fine-grained authorities of Administration-managed staff accounts. */
public interface StaffAuthorityGrantService {
    List<StaffAuthorityGrantResponse> list(UUID staffId);
    StaffAuthorityGrantResponse create(UUID staffId, StaffAuthorityGrantRequest request, ClientRequestMetadata metadata);
    StaffAuthorityGrantResponse update(UUID staffId, UUID grantId, StaffAuthorityGrantRequest request, ClientRequestMetadata metadata);
    void delete(UUID staffId, UUID grantId, ClientRequestMetadata metadata);
    List<StaffAuthorityGrantResponse> replace(UUID staffId, ReplaceStaffAuthoritiesRequest request, ClientRequestMetadata metadata);
}
