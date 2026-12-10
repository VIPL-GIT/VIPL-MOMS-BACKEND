package com.tattvamedha.moms.telemedicine.config;

import com.tattvamedha.moms.telemedicine.video.JitsiVideoProvider;
import com.tattvamedha.moms.telemedicine.video.VideoProvider;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
@org.springframework.scheduling.annotation.EnableScheduling
public class TelemedicineConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock telemedicineClock() {
        return Clock.systemUTC();
    }

    @Bean
    VideoProvider videoProvider(TelemedicineProperties properties, Environment env, Clock clock) {
        return switch (properties.provider()) {
            case JITSI -> new JitsiVideoProvider(properties, env, clock);
        };
    }
}
