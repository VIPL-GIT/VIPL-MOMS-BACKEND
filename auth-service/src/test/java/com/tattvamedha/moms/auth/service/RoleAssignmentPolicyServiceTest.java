package com.tattvamedha.moms.auth.service;

import static org.junit.jupiter.api.Assertions.*;
import com.tattvamedha.moms.auth.dto.request.AssignRoleRequest;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.security.RoleAssignmentContext;
import java.util.*;
import org.junit.jupiter.api.Test;

class RoleAssignmentPolicyServiceTest {
 private final RoleAssignmentPolicyService policy=new RoleAssignmentPolicyService();

 @Test void tenantAdminCanAssignHospitalAdminOnlyInsideOwnTenant() {
  UUID tenant=UUID.randomUUID();UUID hospital=UUID.randomUUID();
  Role role=new Role();role.setCode("HOSPITAL_ADMIN");
  UserAccount target=new UserAccount();target.setOrganizationId(tenant);
  RoleAssignmentContext actor=new RoleAssignmentContext(UUID.randomUUID(),tenant,null,false,
      Set.of("auth.role.assign.scoped"));
  policy.validate(actor,target,role,
      new AssignRoleRequest(UUID.randomUUID(),tenant,hospital,null,null,null));
 }

 @Test void tenantAdminCannotAssignTenantSuperAdmin() {
  UUID tenant=UUID.randomUUID();
  Role role=new Role();role.setCode("TENANT_SUPER_ADMIN");
  UserAccount target=new UserAccount();target.setOrganizationId(tenant);
  RoleAssignmentContext actor=new RoleAssignmentContext(UUID.randomUUID(),tenant,null,false,
      Set.of("auth.role.assign.scoped"));
  assertThrows(InvalidRequestException.class,()->policy.validate(actor,target,role,
      new AssignRoleRequest(UUID.randomUUID(),tenant,null,null,null,null)));
 }
 
 /** Phase 18: an administrator can only assign roles strictly below their own administration level. */
 @Test void administratorsCannotAssignARoleAtOrAboveTheirOwnLevel() {
  UUID tenant=UUID.randomUUID();UUID hospital=UUID.randomUUID();UUID actorId=UUID.randomUUID();
  RoleAssignmentPolicyService leveled=new RoleAssignmentPolicyService();
  leveled.setRoleLevels(new com.tattvamedha.moms.auth.authz.RoleLevels(null){
   @Override public int actorLevel(UUID userId){return userId.equals(actorId)?70:0;}
  });
  UserAccount target=new UserAccount();target.setOrganizationId(tenant);
  RoleAssignmentContext hospitalSuperAdmin=new RoleAssignmentContext(actorId,tenant,hospital,false,Set.of("auth.role.assign.scoped"));
  Role equal=new Role();equal.setCode("HOSPITAL_SUPER_ADMIN");equal.setAdminLevel(70);
  var ex=assertThrows(com.tattvamedha.moms.auth.exception.AccessPolicyViolationException.class,()->leveled.validate(hospitalSuperAdmin,target,equal,
      new AssignRoleRequest(UUID.randomUUID(),tenant,hospital,null,null,null)));
  assertEquals("You cannot assign a role at or above your administration level.",ex.getMessage());
  Role lower=new Role();lower.setCode("HOSPITAL_ADMIN");lower.setAdminLevel(60);
  leveled.validate(hospitalSuperAdmin,target,lower,new AssignRoleRequest(UUID.randomUUID(),tenant,hospital,null,null,null));
  // The prime super administrator is above every level.
  leveled.validate(new RoleAssignmentContext(UUID.randomUUID(),null,null,true,Set.of()),target,equal,
      new AssignRoleRequest(UUID.randomUUID(),tenant,hospital,null,null,null));
 }
}
