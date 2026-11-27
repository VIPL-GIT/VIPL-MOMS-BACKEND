package com.tattvamedha.moms.administration.specification;
import com.tattvamedha.moms.administration.entity.*;
import com.tattvamedha.moms.administration.entity.enums.*;
import java.util.Locale; import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
public final class StaffSpecifications {
 private StaffSpecifications(){}
 public static Specification<Staff> notDeleted(){return (root,q,cb)->cb.isFalse(root.get("deleted"));}
 public static Specification<Staff> tenant(UUID id){return id==null?Specification.<Staff>unrestricted():(r,q,cb)->cb.equal(r.get("tenantId"),id);}
 public static Specification<Staff> type(StaffType v){return v==null?Specification.<Staff>unrestricted():(r,q,cb)->cb.equal(r.get("staffType"),v);}
 public static Specification<Staff> status(StaffStatus v){return v==null?Specification.<Staff>unrestricted():(r,q,cb)->cb.equal(r.get("status"),v);}
 public static Specification<Staff> employmentType(EmploymentType v){return v==null?Specification.<Staff>unrestricted():(r,q,cb)->cb.equal(r.get("employmentType"),v);}
 public static Specification<Staff> hospital(UUID hospitalId){
  if(hospitalId==null)return Specification.<Staff>unrestricted();
  return (root,query,cb)->{
   var sub=query.subquery(UUID.class); var a=sub.from(StaffHospitalAssignment.class); sub.select(a.get("staffId")).where(cb.equal(a.get("staffId"),root.get("id")),cb.equal(a.get("hospitalId"),hospitalId),cb.isTrue(a.get("active")));
   return cb.or(cb.equal(root.get("primaryHospitalId"),hospitalId),cb.exists(sub));
  };
 }
 public static Specification<Staff> department(UUID departmentId){
  if(departmentId==null)return Specification.<Staff>unrestricted();
  return (root,query,cb)->{
   var sub=query.subquery(UUID.class); var a=sub.from(StaffDepartmentAssignment.class); sub.select(a.get("staffId")).where(cb.equal(a.get("staffId"),root.get("id")),cb.equal(a.get("departmentId"),departmentId),cb.isTrue(a.get("active")));
   return cb.or(cb.equal(root.get("primaryDepartmentId"),departmentId),cb.exists(sub));
  };
 }
 public static Specification<Staff> search(String value){
  if(value==null||value.isBlank())return Specification.<Staff>unrestricted(); String p="%"+value.trim().toLowerCase(Locale.ROOT)+"%";
  return (r,q,cb)->cb.or(cb.like(cb.lower(r.get("displayName")),p),cb.like(cb.lower(r.get("employeeCode")),p),cb.like(cb.lower(r.get("workEmail")),p),cb.like(cb.lower(r.get("mobile")),p),cb.like(cb.lower(r.get("designation")),p));
 }
}
