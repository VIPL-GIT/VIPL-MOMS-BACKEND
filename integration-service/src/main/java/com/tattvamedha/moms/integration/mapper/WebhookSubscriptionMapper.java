package com.tattvamedha.moms.integration.mapper;

import com.tattvamedha.moms.integration.dto.response.WebhookSubscriptionResponse;

import com.tattvamedha.moms.integration.entity.WebhookSubscription;
import org.mapstruct.*;

/** MapStruct mapper for Webhook subscription. */
@Mapper(config = PlatformMapperConfig.class)
public interface WebhookSubscriptionMapper {

    
    WebhookSubscriptionResponse toResponse(WebhookSubscription entity);
}
