package com.tattvamedha.moms.tenant.mapper;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.entity.*;
import org.springframework.stereotype.Component;

@Component
public class TenantMapper {
 public TenantResponse tenant(Tenant e) { return new TenantResponse(e.getId(), e.getTenantCode(),
  e.getTenantName(), e.getLegalName(), e.getRegistrationNumber(), e.getTaxNumber(), e.getEmail(),
  e.getMobile(), e.getWebsite(), e.getLogoUrl(), e.getTimezone(), e.getCurrency(), e.getStatus(),
  e.getActivatedAt(), e.getSuspendedAt(), e.getCreatedAt(), e.getUpdatedAt(), e.getLogoFileId()); }
 public TenantAddressResponse address(TenantAddress e) { return new TenantAddressResponse(e.getId(),
  e.getAddressType(), e.getAddressLine1(), e.getAddressLine2(), e.getCity(), e.getDistrict(),
  e.getState(), e.getCountry(), e.getPostalCode(), e.isPrimaryAddress(), e.isActive()); }
 public TenantContactResponse contact(TenantContact e) { return new TenantContactResponse(e.getId(),
  e.getContactType(), e.getContactName(), e.getDesignation(), e.getEmail(), e.getMobile(),
  e.getAlternateMobile(), e.isPrimaryContact(), e.isActive()); }
 public TenantConfigurationResponse config(TenantConfiguration e) { return new TenantConfigurationResponse(
  e.getId(), e.getConfigKey(), e.isEncrypted() ? "********" : e.getConfigValue(),
  e.getValueType(), e.getDescription(), e.isEncrypted()); }
 public TenantBrandingResponse branding(TenantBranding e) { return new TenantBrandingResponse(e.getId(),
  e.getApplicationName(), e.getLogoUrl(), e.getFaviconUrl(), e.getPrimaryColor(),
  e.getSecondaryColor(), e.getSupportEmail(), e.getSupportMobile()); }
 public TenantSubscriptionResponse subscription(TenantSubscription e) { return new TenantSubscriptionResponse(
  e.getId(), e.getPlanCode(), e.getPlanName(), e.getStatus(), e.getStartsOn(), e.getEndsOn(),
  e.getMaximumHospitals(), e.getMaximumUsers(), e.isAutoRenew(), e.getNotes()); }
}
