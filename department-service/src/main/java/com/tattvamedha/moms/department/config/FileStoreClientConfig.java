package com.tattvamedha.moms.department.config;

import com.tattvamedha.moms.common.files.FileReferenceClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Links department images to files in the central file store (records-service). */
@Configuration
public class FileStoreClientConfig {

    @Bean
    @ConditionalOnMissingBean
    FileReferenceClient fileReferenceClient(LoadBalancerClient lb, LoadBalancerRequestFactory requests,
                                            @Value("${moms.security.jwt-secret}") String secret,
                                            @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer) {
        return FileReferenceClient.standalone(lb, requests, secret, "department-service", issuer);
    }
}
