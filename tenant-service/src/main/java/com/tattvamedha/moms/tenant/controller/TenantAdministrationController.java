package com.tattvamedha.moms.tenant.controller;
import com.tattvamedha.moms.tenant.dto.request.*;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.security.JwtActorResolver;
import com.tattvamedha.moms.tenant.service.TenantAdministrationService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/tenants/{tenantId}")
public class TenantAdministrationController {
 private final TenantAdministrationService service;private final JwtActorResolver actors;
 public TenantAdministrationController(TenantAdministrationService service,JwtActorResolver actors){
  this.service=service;this.actors=actors;}
 @PostMapping("/addresses") @PreAuthorize("hasAuthority('tenant.update')")
 public ResponseEntity<TenantAddressResponse> addAddress(@PathVariable UUID tenantId,
  @Valid @RequestBody TenantAddressRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED)
   .body(service.addAddress(tenantId,r,actors.resolve(a)));}
 @GetMapping("/addresses") @PreAuthorize("hasAuthority('tenant.read')")
 public List<TenantAddressResponse> addresses(@PathVariable UUID tenantId,Authentication a){
  return service.addresses(tenantId,actors.resolve(a));}
 @PostMapping("/contacts") @PreAuthorize("hasAuthority('tenant.update')")
 public ResponseEntity<TenantContactResponse> addContact(@PathVariable UUID tenantId,
  @Valid @RequestBody TenantContactRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED)
   .body(service.addContact(tenantId,r,actors.resolve(a)));}
 @GetMapping("/contacts") @PreAuthorize("hasAuthority('tenant.read')")
 public List<TenantContactResponse> contacts(@PathVariable UUID tenantId,Authentication a){
  return service.contacts(tenantId,actors.resolve(a));}
 @PutMapping("/configuration") @PreAuthorize("hasAuthority('tenant.configuration.manage')")
 public TenantConfigurationResponse config(@PathVariable UUID tenantId,
  @Valid @RequestBody TenantConfigurationRequest r,Authentication a){
  return service.upsertConfiguration(tenantId,r,actors.resolve(a));}
 @GetMapping("/configuration") @PreAuthorize("hasAuthority('tenant.read')")
 public List<TenantConfigurationResponse> configs(@PathVariable UUID tenantId,Authentication a){
  return service.configurations(tenantId,actors.resolve(a));}
 @PutMapping("/branding") @PreAuthorize("hasAuthority('tenant.configuration.manage')")
 public TenantBrandingResponse branding(@PathVariable UUID tenantId,
  @Valid @RequestBody TenantBrandingRequest r,Authentication a){
  return service.upsertBranding(tenantId,r,actors.resolve(a));}
 @GetMapping("/branding") @PreAuthorize("hasAuthority('tenant.read')")
 public TenantBrandingResponse branding(@PathVariable UUID tenantId,Authentication a){
  return service.branding(tenantId,actors.resolve(a));}
 @PostMapping("/subscriptions") @PreAuthorize("hasAuthority('tenant.subscription.manage')")
 public ResponseEntity<TenantSubscriptionResponse> subscription(@PathVariable UUID tenantId,
  @Valid @RequestBody TenantSubscriptionRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED)
   .body(service.addSubscription(tenantId,r,actors.resolve(a)));}
 @GetMapping("/subscriptions") @PreAuthorize("hasAuthority('tenant.subscription.read')")
 public List<TenantSubscriptionResponse> subscriptions(@PathVariable UUID tenantId,Authentication a){
  return service.subscriptions(tenantId,actors.resolve(a));}

 @PutMapping("/addresses/{addressId}") @PreAuthorize("hasAuthority('tenant.update')")
 public TenantAddressResponse updateAddress(@PathVariable UUID tenantId,@PathVariable UUID addressId,
  @Valid @RequestBody TenantAddressRequest r,Authentication a){return service.updateAddress(tenantId,addressId,r,actors.resolve(a));}
 @DeleteMapping("/addresses/{addressId}") @PreAuthorize("hasAuthority('tenant.update')")
 public ResponseEntity<Void> deleteAddress(@PathVariable UUID tenantId,@PathVariable UUID addressId,Authentication a){
  service.deleteAddress(tenantId,addressId,actors.resolve(a));return ResponseEntity.noContent().build();}
 @PutMapping("/contacts/{contactId}") @PreAuthorize("hasAuthority('tenant.update')")
 public TenantContactResponse updateContact(@PathVariable UUID tenantId,@PathVariable UUID contactId,
  @Valid @RequestBody TenantContactRequest r,Authentication a){return service.updateContact(tenantId,contactId,r,actors.resolve(a));}
 @DeleteMapping("/contacts/{contactId}") @PreAuthorize("hasAuthority('tenant.update')")
 public ResponseEntity<Void> deleteContact(@PathVariable UUID tenantId,@PathVariable UUID contactId,Authentication a){
  service.deleteContact(tenantId,contactId,actors.resolve(a));return ResponseEntity.noContent().build();}
 @DeleteMapping("/configuration/{configKey}") @PreAuthorize("hasAuthority('tenant.configuration.manage')")
 public ResponseEntity<Void> deleteConfiguration(@PathVariable UUID tenantId,@PathVariable String configKey,Authentication a){
  service.deleteConfiguration(tenantId,configKey,actors.resolve(a));return ResponseEntity.noContent().build();}
 @PutMapping("/subscriptions/{subscriptionId}") @PreAuthorize("hasAuthority('tenant.subscription.manage')")
 public TenantSubscriptionResponse updateSubscription(@PathVariable UUID tenantId,@PathVariable UUID subscriptionId,
  @Valid @RequestBody TenantSubscriptionRequest r,Authentication a){return service.updateSubscription(tenantId,subscriptionId,r,actors.resolve(a));}
}
