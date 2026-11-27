package com.tattvamedha.moms.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.config.PrimeSuperAdminProperties;
import com.tattvamedha.moms.auth.config.ProfileImageStorageProperties;

/** Entry point for the MOMS authentication and RBAC service. */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({
        AuthSecurityProperties.class,
        PrimeSuperAdminProperties.class,
        ProfileImageStorageProperties.class
})
public class AuthServiceApplication {
    private static final Logger log = LoggerFactory.getLogger(AuthServiceApplication.class);

    public static void main(String[] args) {
        log.info("Starting MOMS Auth Service");
        SpringApplication.run(AuthServiceApplication.class, args);
    }
}
