package com.tattvamedha.moms.integration.mapper;

import com.tattvamedha.moms.integration.dto.response.WebhookDeliveryResponse;

import com.tattvamedha.moms.integration.entity.WebhookDelivery;
import org.mapstruct.*;

/** MapStruct mapper for Webhook delivery. */
@Mapper(config = PlatformMapperConfig.class)
public interface WebhookDeliveryMapper {

    @Mapping(target = "subscriptionId", source = "subscription.id")
    WebhookDeliveryResponse toResponse(WebhookDelivery entity);
}
