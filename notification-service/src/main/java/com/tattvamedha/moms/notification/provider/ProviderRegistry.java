package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.ProviderUnavailableException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ProviderRegistry {
    private final Map<NotificationChannel, NotificationProvider> providers = new EnumMap<>(NotificationChannel.class);

    public ProviderRegistry(List<NotificationProvider> providerList) {
        for (NotificationProvider provider : providerList) {
            NotificationProvider previous = providers.put(provider.channel(), provider);
            if (previous != null) {
                throw new IllegalStateException("Multiple providers registered for channel " + provider.channel());
            }
        }
    }

    public NotificationProvider providerFor(NotificationChannel channel) {
        NotificationProvider provider = providers.get(channel);
        if (provider == null) {
            throw new ProviderUnavailableException("PROVIDER_NOT_CONFIGURED", "No notification provider is configured for " + channel);
        }
        return provider;
    }
}
