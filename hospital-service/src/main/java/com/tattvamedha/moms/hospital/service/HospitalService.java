package com.tattvamedha.moms.hospital.service;
import com.tattvamedha.moms.hospital.dto.request.*;import com.tattvamedha.moms.hospital.dto.response.*;import com.tattvamedha.moms.hospital.entity.enums.HospitalStatus;import com.tattvamedha.moms.hospital.security.CurrentActor;import java.util.*;import org.springframework.data.domain.*;
public interface HospitalService {
 HospitalResponse create(CreateHospitalRequest r, CurrentActor a, String authorizationHeader);Page<HospitalResponse> list(UUID tenantId,String search,HospitalStatus status,Pageable p,CurrentActor a);
 HospitalResponse get(UUID id,CurrentActor a);HospitalResponse update(UUID id,UpdateHospitalRequest r,CurrentActor a);HospitalResponse changeStatus(UUID id,ChangeHospitalStatusRequest r,CurrentActor a);
 com.tattvamedha.moms.common.api.PageResponse<HospitalStatusHistoryResponse> history(UUID id, int page, int size, CurrentActor a);com.tattvamedha.moms.common.api.PageResponse<HospitalAuditResponse> audit(UUID id, int page, int size, CurrentActor a);
}
