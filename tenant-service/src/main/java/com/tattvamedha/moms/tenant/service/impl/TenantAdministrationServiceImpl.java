package com.tattvamedha.moms.tenant.service.impl;
import com.tattvamedha.moms.tenant.dto.request.*;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.entity.*;
import com.tattvamedha.moms.tenant.exception.*;
import com.tattvamedha.moms.tenant.mapper.TenantMapper;
import com.tattvamedha.moms.tenant.repository.*;
import com.tattvamedha.moms.tenant.security.*;
import com.tattvamedha.moms.tenant.service.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantAdministrationServiceImpl implements TenantAdministrationService {
 private final TenantRepository tenants; private final TenantAddressRepository addresses;
 private final TenantContactRepository contacts; private final TenantConfigurationRepository configurations;
 private final TenantBrandingRepository brandings; private final TenantSubscriptionRepository subscriptions;
 private final TenantMapper mapper; private final TenantAccessGuard guard; private final TenantAuditService audit;
 public TenantAdministrationServiceImpl(TenantRepository tenants,TenantAddressRepository addresses,
  TenantContactRepository contacts,TenantConfigurationRepository configurations,
  TenantBrandingRepository brandings,TenantSubscriptionRepository subscriptions,
  TenantMapper mapper,TenantAccessGuard guard,TenantAuditService audit){
  this.tenants=tenants;this.addresses=addresses;this.contacts=contacts;this.configurations=configurations;
  this.brandings=brandings;this.subscriptions=subscriptions;this.mapper=mapper;this.guard=guard;this.audit=audit;
 }
 @Override @Transactional public TenantAddressResponse addAddress(UUID id,TenantAddressRequest r,CurrentActor a){
  Tenant t=access(id,a);TenantAddress e=new TenantAddress();e.setTenant(t);e.setAddressType(r.addressType());
  e.setAddressLine1(r.addressLine1());e.setAddressLine2(r.addressLine2());e.setCity(r.city());
  e.setDistrict(r.district());e.setState(r.state());e.setCountry(r.country());e.setPostalCode(r.postalCode());
  e.setPrimaryAddress(r.primaryAddress());e.setCreatedBy(a.userId());e=addresses.save(e);
  audit.record(id,a.userId(),"ADDRESS_ADDED","TenantAddress",e.getId(),"Tenant address added");return mapper.address(e);
 }
 @Override @Transactional(readOnly=true) public List<TenantAddressResponse> addresses(UUID id,CurrentActor a){
  access(id,a);return addresses.findAllByTenantIdOrderByPrimaryAddressDescCreatedAtAsc(id).stream().map(mapper::address).toList();}
 @Override @Transactional public TenantContactResponse addContact(UUID id,TenantContactRequest r,CurrentActor a){
  Tenant t=access(id,a);TenantContact e=new TenantContact();e.setTenant(t);e.setContactType(r.contactType());
  e.setContactName(r.contactName());e.setDesignation(r.designation());e.setEmail(r.email());e.setMobile(r.mobile());
  e.setAlternateMobile(r.alternateMobile());e.setPrimaryContact(r.primaryContact());e.setCreatedBy(a.userId());e=contacts.save(e);
  audit.record(id,a.userId(),"CONTACT_ADDED","TenantContact",e.getId(),"Tenant contact added");return mapper.contact(e);}
 @Override @Transactional(readOnly=true) public List<TenantContactResponse> contacts(UUID id,CurrentActor a){
  access(id,a);return contacts.findAllByTenantIdOrderByPrimaryContactDescCreatedAtAsc(id).stream().map(mapper::contact).toList();}
 @Override @Transactional public TenantConfigurationResponse upsertConfiguration(UUID id,TenantConfigurationRequest r,CurrentActor a){
  Tenant t=access(id,a);TenantConfiguration e=configurations.findByTenantIdAndConfigKeyIgnoreCase(id,r.configKey())
   .orElseGet(TenantConfiguration::new);e.setTenant(t);e.setConfigKey(r.configKey().trim().toLowerCase(Locale.ROOT));
  e.setConfigValue(r.configValue());e.setValueType(r.valueType().trim().toUpperCase(Locale.ROOT));
  e.setDescription(r.description());e.setEncrypted(r.encrypted());e.setUpdatedBy(a.userId());
  if(e.getCreatedBy()==null)e.setCreatedBy(a.userId());e=configurations.save(e);
  audit.record(id,a.userId(),"CONFIGURATION_UPSERTED","TenantConfiguration",e.getId(),e.getConfigKey());return mapper.config(e);}
 @Override @Transactional(readOnly=true) public List<TenantConfigurationResponse> configurations(UUID id,CurrentActor a){
  access(id,a);return configurations.findAllByTenantIdOrderByConfigKeyAsc(id).stream().map(mapper::config).toList();}
 @Override @Transactional public TenantBrandingResponse upsertBranding(UUID id,TenantBrandingRequest r,CurrentActor a){
  Tenant t=access(id,a);TenantBranding e=brandings.findByTenantId(id).orElseGet(TenantBranding::new);e.setTenant(t);
  e.setApplicationName(r.applicationName());e.setLogoUrl(r.logoUrl());e.setFaviconUrl(r.faviconUrl());
  e.setPrimaryColor(r.primaryColor());e.setSecondaryColor(r.secondaryColor());e.setSupportEmail(r.supportEmail());
  e.setSupportMobile(r.supportMobile());e.setUpdatedBy(a.userId());if(e.getCreatedBy()==null)e.setCreatedBy(a.userId());
  e=brandings.save(e);audit.record(id,a.userId(),"BRANDING_UPDATED","TenantBranding",e.getId(),"Tenant branding updated");
  return mapper.branding(e);}
 @Override @Transactional(readOnly=true) public TenantBrandingResponse branding(UUID id,CurrentActor a){
  access(id,a);return brandings.findByTenantId(id).map(mapper::branding)
   .orElseThrow(()->new ResourceNotFoundException("Tenant branding not configured"));}
 @Override @Transactional public TenantSubscriptionResponse addSubscription(UUID id,TenantSubscriptionRequest r,CurrentActor a){
  guard.requirePrime(a);if(true)throw new com.tattvamedha.moms.common.exception.MomsException(org.springframework.http.HttpStatus.GONE,"USE_LICENSING","Subscriptions are now managed in Licensing (plans, licences, renewals). Use Licensing → Subscriptions.");Tenant t=access(id,a);
  if(r.endsOn()!=null&&!r.endsOn().isAfter(r.startsOn()))throw new InvalidRequestException("endsOn must be after startsOn");
  TenantSubscription e=new TenantSubscription();e.setTenant(t);e.setPlanCode(r.planCode().trim().toUpperCase(Locale.ROOT));
  e.setPlanName(r.planName());e.setStatus(r.status());e.setStartsOn(r.startsOn());e.setEndsOn(r.endsOn());
  e.setMaximumHospitals(r.maximumHospitals());e.setMaximumUsers(r.maximumUsers());e.setAutoRenew(r.autoRenew());
  e.setNotes(r.notes());e.setCreatedBy(a.userId());e=subscriptions.save(e);
  audit.record(id,a.userId(),"SUBSCRIPTION_ADDED","TenantSubscription",e.getId(),e.getPlanCode());return mapper.subscription(e);}
 @Override @Transactional(readOnly=true) public List<TenantSubscriptionResponse> subscriptions(UUID id,CurrentActor a){
  access(id,a);return subscriptions.findAllByTenantIdOrderByStartsOnDesc(id).stream().map(mapper::subscription).toList();}
 private Tenant access(UUID id,CurrentActor a){guard.requireTenantScope(a,id);return tenants.findByIdAndDeletedFalse(id)
  .orElseThrow(()->new ResourceNotFoundException("Tenant not found"));}

 // ---- Edit / delete (every change is audited) ----
 @Override @Transactional public TenantAddressResponse updateAddress(UUID id,UUID itemId,TenantAddressRequest r,CurrentActor a){
  access(id,a);TenantAddress e=addresses.findById(itemId).filter(x->x.getTenant().getId().equals(id))
   .orElseThrow(()->new ResourceNotFoundException("Tenant address not found"));e.setAddressType(r.addressType());
  e.setAddressLine1(r.addressLine1());e.setAddressLine2(r.addressLine2());e.setCity(r.city());
  e.setDistrict(r.district());e.setState(r.state());e.setCountry(r.country());e.setPostalCode(r.postalCode());
  e.setPrimaryAddress(r.primaryAddress());e.setUpdatedBy(a.userId());e=addresses.save(e);
  audit.record(id,a.userId(),"ADDRESS_UPDATED","TenantAddress",e.getId(),"Tenant address updated");return mapper.address(e);}
 @Override @Transactional public void deleteAddress(UUID id,UUID itemId,CurrentActor a){
  access(id,a);TenantAddress e=addresses.findById(itemId).filter(x->x.getTenant().getId().equals(id))
   .orElseThrow(()->new ResourceNotFoundException("Tenant address not found"));addresses.delete(e);
  audit.record(id,a.userId(),"ADDRESS_DELETED","TenantAddress",itemId,"Tenant address deleted");}
 @Override @Transactional public TenantContactResponse updateContact(UUID id,UUID itemId,TenantContactRequest r,CurrentActor a){
  access(id,a);TenantContact e=contacts.findById(itemId).filter(x->x.getTenant().getId().equals(id))
   .orElseThrow(()->new ResourceNotFoundException("Tenant contact not found"));e.setContactType(r.contactType());
  e.setContactName(r.contactName());e.setDesignation(r.designation());e.setEmail(r.email());e.setMobile(r.mobile());
  e.setAlternateMobile(r.alternateMobile());e.setPrimaryContact(r.primaryContact());e.setUpdatedBy(a.userId());e=contacts.save(e);
  audit.record(id,a.userId(),"CONTACT_UPDATED","TenantContact",e.getId(),"Tenant contact updated");return mapper.contact(e);}
 @Override @Transactional public void deleteContact(UUID id,UUID itemId,CurrentActor a){
  access(id,a);TenantContact e=contacts.findById(itemId).filter(x->x.getTenant().getId().equals(id))
   .orElseThrow(()->new ResourceNotFoundException("Tenant contact not found"));contacts.delete(e);
  audit.record(id,a.userId(),"CONTACT_DELETED","TenantContact",itemId,"Tenant contact deleted");}
 @Override @Transactional public void deleteConfiguration(UUID id,String key,CurrentActor a){
  access(id,a);TenantConfiguration e=configurations.findByTenantIdAndConfigKeyIgnoreCase(id,key)
   .orElseThrow(()->new ResourceNotFoundException("Configuration key not found"));configurations.delete(e);
  audit.record(id,a.userId(),"CONFIGURATION_DELETED","TenantConfiguration",e.getId(),e.getConfigKey());}
 @Override @Transactional public TenantSubscriptionResponse updateSubscription(UUID id,UUID itemId,TenantSubscriptionRequest r,CurrentActor a){
  guard.requirePrime(a);if(true)throw new com.tattvamedha.moms.common.exception.MomsException(org.springframework.http.HttpStatus.GONE,"USE_LICENSING","Subscriptions are now managed in Licensing (plans, licences, renewals). Use Licensing → Subscriptions.");access(id,a);
  if(r.endsOn()!=null&&!r.endsOn().isAfter(r.startsOn()))throw new InvalidRequestException("endsOn must be after startsOn");
  TenantSubscription e=subscriptions.findById(itemId).filter(x->x.getTenant().getId().equals(id))
   .orElseThrow(()->new ResourceNotFoundException("Tenant subscription not found"));
  e.setPlanCode(r.planCode().trim().toUpperCase(Locale.ROOT));e.setPlanName(r.planName());e.setStatus(r.status());
  e.setStartsOn(r.startsOn());e.setEndsOn(r.endsOn());e.setMaximumHospitals(r.maximumHospitals());
  e.setMaximumUsers(r.maximumUsers());e.setAutoRenew(r.autoRenew());e.setNotes(r.notes());e.setUpdatedBy(a.userId());
  e=subscriptions.save(e);audit.record(id,a.userId(),"SUBSCRIPTION_UPDATED","TenantSubscription",e.getId(),e.getPlanCode()+" "+e.getStatus());
  return mapper.subscription(e);}
}
