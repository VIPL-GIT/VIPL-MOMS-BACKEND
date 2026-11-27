package com.tattvamedha.moms.tenant.service;
import com.tattvamedha.moms.tenant.dto.request.*;
import com.tattvamedha.moms.tenant.dto.response.*;
import com.tattvamedha.moms.tenant.security.CurrentActor;
import java.util.*;
public interface TenantAdministrationService {
 TenantAddressResponse addAddress(UUID tenantId, TenantAddressRequest request, CurrentActor actor);
 List<TenantAddressResponse> addresses(UUID tenantId, CurrentActor actor);
 TenantContactResponse addContact(UUID tenantId, TenantContactRequest request, CurrentActor actor);
 List<TenantContactResponse> contacts(UUID tenantId, CurrentActor actor);
 TenantConfigurationResponse upsertConfiguration(UUID tenantId, TenantConfigurationRequest request, CurrentActor actor);
 List<TenantConfigurationResponse> configurations(UUID tenantId, CurrentActor actor);
 TenantBrandingResponse upsertBranding(UUID tenantId, TenantBrandingRequest request, CurrentActor actor);
 TenantBrandingResponse branding(UUID tenantId, CurrentActor actor);
 TenantSubscriptionResponse addSubscription(UUID tenantId, TenantSubscriptionRequest request, CurrentActor actor);
 List<TenantSubscriptionResponse> subscriptions(UUID tenantId, CurrentActor actor);
 TenantAddressResponse updateAddress(UUID tenantId, UUID addressId, TenantAddressRequest request, CurrentActor actor);
 void deleteAddress(UUID tenantId, UUID addressId, CurrentActor actor);
 TenantContactResponse updateContact(UUID tenantId, UUID contactId, TenantContactRequest request, CurrentActor actor);
 void deleteContact(UUID tenantId, UUID contactId, CurrentActor actor);
 void deleteConfiguration(UUID tenantId, String configKey, CurrentActor actor);
 /** Subscriptions are never deleted (billing history); change the status to cancel or expire one. */
 TenantSubscriptionResponse updateSubscription(UUID tenantId, UUID subscriptionId, TenantSubscriptionRequest request, CurrentActor actor);
}
