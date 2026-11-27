package com.tattvamedha.moms.auth.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfig {
    private static final Logger log = LoggerFactory.getLogger(PasswordConfig.class);

    @Bean
    PasswordEncoder passwordEncoder(AuthSecurityProperties properties) {
        log.info("Configuring BCrypt password encoder strength={}", properties.getBcryptStrength());
        return new BCryptPasswordEncoder(properties.getBcryptStrength());
    }
}
