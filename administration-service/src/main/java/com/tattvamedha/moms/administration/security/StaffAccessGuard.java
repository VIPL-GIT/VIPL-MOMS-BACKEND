package com.tattvamedha.moms.administration.security;
import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.exception.ForbiddenOperationException;
import com.tattvamedha.moms.administration.repository.StaffHospitalAssignmentRepository;
import java.util.Objects; import java.util.UUID;
import org.springframework.stereotype.Component;
@Component
public class StaffAccessGuard {
 private final StaffHospitalAssignmentRepository hospitalAssignments;
 public StaffAccessGuard(StaffHospitalAssignmentRepository hospitalAssignments){this.hospitalAssignments=hospitalAssignments;}
 public void requireTenantScope(CurrentActor actor,UUID tenantId){if(actor.primeSuperAdmin())return; if(actor.organizationId()==null)throw new ForbiddenOperationException("Authenticated user has no tenant scope"); if(!Objects.equals(actor.organizationId(),tenantId))throw new ForbiddenOperationException("Staff operation is outside your tenant scope");}
 /** The hospital this request works in: another hospital auth-service confirmed for it (multi-hospital staff), else the token's. */
 UUID workingHospital(CurrentActor actor){return com.tattvamedha.moms.common.authz.AuthzContext.current().filter(a->a.hospitalAuthorized()&&a.hospitalId()!=null&&Objects.equals(a.tenantId(),actor.organizationId())).map(com.tattvamedha.moms.common.authz.EffectiveAccess::hospitalId).orElse(actor.hospitalId());}
 public void requireHospitalScope(CurrentActor actor,UUID tenantId,UUID hospitalId){requireTenantScope(actor,tenantId); if(!actor.primeSuperAdmin()&&actor.hospitalId()!=null&&!Objects.equals(actor.hospitalId(),hospitalId)&&!com.tattvamedha.moms.common.authz.AuthzContext.hospitalAuthorized(actor.organizationId(),hospitalId))throw new ForbiddenOperationException("You do not have access to this hospital.");}
 public void requireRead(CurrentActor actor,Staff staff){requireTenantScope(actor,staff.getTenantId()); UUID here=actor.hospitalId()==null?null:workingHospital(actor); if(!actor.primeSuperAdmin()&&here!=null&&!Objects.equals(here,staff.getPrimaryHospitalId())&&!hospitalAssignments.existsByStaffIdAndHospitalIdAndActiveTrue(staff.getId(),here)) throw new ForbiddenOperationException("Staff member is outside your hospital scope");}
 public void requireManage(CurrentActor actor,Staff staff){requireRead(actor,staff); if(!actor.primeSuperAdmin()&&!actor.hasAny("administration.manage","administration.staff.manage","administration.staff.update","staff.manage","staff.update","hospital.internal.manage")) throw new ForbiddenOperationException("Staff management authority is required");}
}
