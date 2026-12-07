package com.tattvamedha.moms.tenant.controller;
import com.tattvamedha.moms.tenant.dto.request.*;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import com.tattvamedha.moms.tenant.security.JwtActorResolver;
import com.tattvamedha.moms.tenant.service.TenantService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/tenants")
public class TenantController {
 private final TenantService service; private final JwtActorResolver actors;
 public TenantController(TenantService service,JwtActorResolver actors){this.service=service;this.actors=actors;}
 @PostMapping @PreAuthorize("hasAuthority('tenant.create')")
 public ResponseEntity<TenantResponse> create(@Valid @RequestBody CreateTenantRequest r,Authentication a){
  return ResponseEntity.status(HttpStatus.CREATED).body(service.create(r,actors.resolve(a)));}
 @GetMapping @PreAuthorize("hasAuthority('tenant.read')")
 public com.tattvamedha.moms.common.api.PageResponse<TenantResponse> list(@RequestParam(required=false)String search,
  @RequestParam(required=false)TenantStatus status,@PageableDefault(size=20,sort="tenantName")Pageable p,Authentication a){
  return com.tattvamedha.moms.common.api.PageResponse.of(service.list(search,status,p,actors.resolve(a)),v->v);}
 @GetMapping("/{id}") @PreAuthorize("hasAuthority('tenant.read')")
 public TenantResponse get(@PathVariable UUID id,Authentication a){return service.get(id,actors.resolve(a));}
 @PutMapping("/{id}") @PreAuthorize("hasAuthority('tenant.update')")
 public TenantResponse update(@PathVariable UUID id,@Valid @RequestBody UpdateTenantRequest r,Authentication a){
  return service.update(id,r,actors.resolve(a));}
 @PatchMapping("/{id}/status") @PreAuthorize("hasAuthority('tenant.status.update')")
 public TenantResponse status(@PathVariable UUID id,@Valid @RequestBody ChangeTenantStatusRequest r,Authentication a){
  return service.changeStatus(id,r,actors.resolve(a));}
 @GetMapping("/{id}/status-history") @PreAuthorize("hasAuthority('tenant.history.read')")
 public com.tattvamedha.moms.common.api.PageResponse<TenantStatusHistoryResponse> history(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,Authentication a){
  return service.history(id,page,size,actors.resolve(a));}
 @GetMapping("/{id}/audit-history") @PreAuthorize("hasAuthority('tenant.audit.read')")
 public com.tattvamedha.moms.common.api.PageResponse<TenantAuditResponse> audit(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,Authentication a){
  return service.audit(id,page,size,actors.resolve(a));}
}
