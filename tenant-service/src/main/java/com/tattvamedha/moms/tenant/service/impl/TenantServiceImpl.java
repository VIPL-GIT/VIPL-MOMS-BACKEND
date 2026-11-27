package com.tattvamedha.moms.tenant.service.impl;

import com.tattvamedha.moms.tenant.dto.request.*;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.entity.*;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import com.tattvamedha.moms.tenant.exception.*;
import com.tattvamedha.moms.tenant.mapper.TenantMapper;
import com.tattvamedha.moms.tenant.repository.*;
import com.tattvamedha.moms.tenant.security.*;
import com.tattvamedha.moms.tenant.service.*;
import com.tattvamedha.moms.tenant.specification.TenantSpecifications;
import java.time.Instant;
import java.util.*;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantServiceImpl implements TenantService {
 private static final Logger log=LoggerFactory.getLogger(TenantServiceImpl.class);
 private final TenantRepository tenants; private final TenantStatusHistoryRepository history;
 private final TenantAuditLogRepository audits; private final TenantMapper mapper;
 private final TenantAccessGuard guard; private final TenantAuditService auditService;
 private final String defaultTimezone; private final String defaultCurrency;
 public TenantServiceImpl(TenantRepository tenants, TenantStatusHistoryRepository history,
  TenantAuditLogRepository audits, TenantMapper mapper, TenantAccessGuard guard,
  TenantAuditService auditService,
  @Value("${moms.tenant.default-timezone:UTC}") String defaultTimezone,
  @Value("${moms.tenant.default-currency:INR}") String defaultCurrency) {
  this.tenants=tenants; this.history=history; this.audits=audits; this.mapper=mapper;
  this.guard=guard; this.auditService=auditService; this.defaultTimezone=defaultTimezone;
  this.defaultCurrency=defaultCurrency;
 }
 @Override @Transactional
 public TenantResponse create(CreateTenantRequest r, CurrentActor actor) {
  guard.requirePrime(actor);
  String code=r.tenantCode().trim().toUpperCase(Locale.ROOT);
  if(tenants.existsByTenantCodeIgnoreCase(code)) throw new ConflictException("Tenant code already exists");
  Tenant e=new Tenant(); e.setTenantCode(code); apply(e,r); e.setStatus(TenantStatus.DRAFT);
  e.setCreatedBy(actor.userId()); e=tenants.save(e);
  statusRecord(e,null,TenantStatus.DRAFT,"Tenant created",actor.userId());
  auditService.record(e.getId(),actor.userId(),"TENANT_CREATED","Tenant",e.getId(),"Tenant "+code+" created");
  log.info("Tenant created tenantId={} code={} actorId={}",e.getId(),code,actor.userId());
  return mapper.tenant(e);
 }
 @Override @Transactional(readOnly=true)
 public Page<TenantResponse> list(String search,TenantStatus status,Pageable pageable,CurrentActor actor) {
  if(!actor.primeSuperAdmin()) {
   if(actor.organizationId()==null) throw new ForbiddenOperationException("No tenant scope is present");
   return tenants.findByIdAndDeletedFalse(actor.organizationId())
    .map(t -> new PageImpl<>(List.of(mapper.tenant(t)),pageable,1))
    .orElseGet(() -> new PageImpl<>(List.of(),pageable,0));
  }
  Specification<Tenant> spec = Specification.allOf(
    TenantSpecifications.notDeleted(),
    TenantSpecifications.status(status),
    TenantSpecifications.search(search));
  log.debug("Listing tenants searchPresent={} status={} page={} size={}",
    search != null && !search.isBlank(), status, pageable.getPageNumber(), pageable.getPageSize());
  return tenants.findAll(spec,pageable).map(mapper::tenant);
 }
 @Override @Transactional(readOnly=true)
 public TenantResponse get(UUID id,CurrentActor actor){guard.requireTenantScope(actor,id);return mapper.tenant(required(id));}
 @Override @Transactional
 public TenantResponse update(UUID id,UpdateTenantRequest r,CurrentActor actor){
  guard.requireTenantScope(actor,id); Tenant e=required(id); apply(e,r); e.setUpdatedBy(actor.userId());
  e=tenants.save(e); auditService.record(id,actor.userId(),"TENANT_UPDATED","Tenant",id,"Tenant master updated");
  return mapper.tenant(e);
 }
 @Override @Transactional
 public TenantResponse changeStatus(UUID id,ChangeTenantStatusRequest r,CurrentActor actor){
  guard.requireTenantScope(actor,id);
  if((r.status()==TenantStatus.TERMINATED || r.status()==TenantStatus.ARCHIVED)&&!actor.primeSuperAdmin())
   throw new ForbiddenOperationException("Only Prime Super Admin can terminate or archive a tenant");
  Tenant e=required(id); TenantStatus before=e.getStatus(); validateTransition(before,r.status());
  e.setStatus(r.status()); Instant now=Instant.now();
  if(r.status()==TenantStatus.ACTIVE)e.setActivatedAt(now);
  if(r.status()==TenantStatus.SUSPENDED)e.setSuspendedAt(now);
  if(r.status()==TenantStatus.TERMINATED)e.setTerminatedAt(now);
  if(r.status()==TenantStatus.ARCHIVED){e.setArchivedAt(now);e.setDeleted(true);}
  e.setUpdatedBy(actor.userId()); e=tenants.save(e);
  statusRecord(e,before,r.status(),r.reason(),actor.userId());
  auditService.record(id,actor.userId(),"TENANT_STATUS_CHANGED","Tenant",id,before+" -> "+r.status());
  return mapper.tenant(e);
 }
 @Override @Transactional(readOnly=true)
 public com.tattvamedha.moms.common.api.PageResponse<TenantStatusHistoryResponse> history(UUID id,int page,int size,CurrentActor actor){
  guard.requireTenantScope(actor,id); required(id);
  return com.tattvamedha.moms.common.api.PageResponse.of(history.findByTenantId(id,com.tattvamedha.moms.common.api.PageRequests.newestFirst(page,size)),
   h->new TenantStatusHistoryResponse(h.getId(),h.getFromStatus(),h.getToStatus(),
    h.getReason(),h.getChangedBy(),h.getCreatedAt()));
 }
 @Override @Transactional(readOnly=true)
 public com.tattvamedha.moms.common.api.PageResponse<TenantAuditResponse> audit(UUID id,int page,int size,CurrentActor actor){
  guard.requireTenantScope(actor,id); required(id);
  return com.tattvamedha.moms.common.api.PageResponse.of(audits.findByTenantId(id,com.tattvamedha.moms.common.api.PageRequests.newestFirst(page,size)),
   a->new TenantAuditResponse(a.getId(),a.getActorId(),a.getAction(),a.getEntityType(),
    a.getEntityId(),a.getDescription(),a.getCorrelationId(),a.getCreatedAt()));
 }
 private Tenant required(UUID id){return tenants.findByIdAndDeletedFalse(id)
  .orElseThrow(()->new ResourceNotFoundException("Tenant not found"));}
 private void apply(Tenant e,CreateTenantRequest r){
  e.setTenantName(r.tenantName().trim());e.setLegalName(r.legalName().trim());
  e.setRegistrationNumber(r.registrationNumber());e.setTaxNumber(r.taxNumber());e.setEmail(r.email());
  e.setMobile(r.mobile());e.setWebsite(r.website());e.setLogoUrl(r.logoUrl());
  e.setTimezone(blank(r.timezone())?defaultTimezone:r.timezone().trim());
  e.setCurrency(blank(r.currency())?defaultCurrency:r.currency().trim().toUpperCase(Locale.ROOT));
 }
 private void apply(Tenant e,UpdateTenantRequest r){
  e.setTenantName(r.tenantName().trim());e.setLegalName(r.legalName().trim());
  e.setRegistrationNumber(r.registrationNumber());e.setTaxNumber(r.taxNumber());e.setEmail(r.email());
  e.setMobile(r.mobile());e.setWebsite(r.website());e.setLogoUrl(r.logoUrl());
  e.setTimezone(r.timezone().trim());e.setCurrency(r.currency().trim().toUpperCase(Locale.ROOT));
 }
 private boolean blank(String v){return v==null||v.isBlank();}
 private void statusRecord(Tenant t,TenantStatus from,TenantStatus to,String reason,UUID actor){
  TenantStatusHistory h=new TenantStatusHistory();h.setTenant(t);h.setFromStatus(from);h.setToStatus(to);
  h.setReason(reason);h.setChangedBy(actor);h.setCreatedBy(actor);history.save(h);
 }
 private void validateTransition(TenantStatus from,TenantStatus to){
  if(from==to)throw new InvalidRequestException("The organisation is already "+to.name().toLowerCase().replace('_',' ')+".");
  if(from==TenantStatus.ARCHIVED)throw new InvalidRequestException("Archived tenant cannot change status");
  if(from==TenantStatus.TERMINATED&&to!=TenantStatus.ARCHIVED)
   throw new InvalidRequestException("Terminated tenant can only be archived");
 }
}
