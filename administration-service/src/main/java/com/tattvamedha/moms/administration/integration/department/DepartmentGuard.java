package com.tattvamedha.moms.administration.integration.department;

import com.tattvamedha.moms.common.client.DepartmentDirectoryClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import com.tattvamedha.moms.administration.exception.InvalidRequestException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * A new department reference must point at an existing, ACTIVE department of the same hospital. Permanent
 * department deletion relies on this: once a department is inactive, nothing new can start referring to it.
 * Fails closed when department-service cannot answer.
 */
@Component
public class DepartmentGuard {

    private final DepartmentDirectoryClient directory;

    @Autowired
    public DepartmentGuard(LoadBalancerClient loadBalancerClient, LoadBalancerRequestFactory requestFactory,
                           @Value("${moms.security.jwt-secret}") String secret,
                           @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                           @Value("${moms.department.lookup.timeout-ms:3000}") int timeoutMs) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(timeoutMs, 2000)));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        RestClient client = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, requestFactory)).build();
        this.directory = new DepartmentDirectoryClient(client,
                new ServiceTokenIssuer(secret, "administration-service", issuer, List.of("moms-platform", "department-service")));
    }

    DepartmentGuard(DepartmentDirectoryClient directory) {
        this.directory = directory;
    }

    /** Returns the department (authoritative name for snapshots), or {@code null} when none was chosen. */
    public DepartmentRef requireActive(UUID tenantId, UUID hospitalId, UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        DepartmentRef d;
        try {
            d = directory.find(departmentId, tenantId, hospitalId)
                    .filter(found -> hospitalId == null || hospitalId.equals(found.hospitalId()))
                    .orElseThrow(() -> new InvalidRequestException("Department was not found at this hospital."));
        } catch (DepartmentDirectoryClient.DirectoryUnavailableException ex) {
            throw new com.tattvamedha.moms.administration.exception.ServiceUnavailableException("The department could not be confirmed right now. Please try again shortly.");
        }
        if (!"ACTIVE".equals(d.status())) {
            throw new InvalidRequestException(d.name() + " is " + d.status().toLowerCase() + ". Choose an active department.");
        }
        return d;
    }
}
