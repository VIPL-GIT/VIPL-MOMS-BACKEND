package com.tattvamedha.moms.common.files;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.security.Scope;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;

/**
 * How a business service links a stored file to one of its records. The file bytes and metadata live only in the
 * central file store (records-service); the business record keeps the file id. Uploading happens from the client
 * straight to the file store; the business service then calls {@link #attach} inside its own update, which checks
 * that the file is of the right kind, belongs to the same organisation and was uploaded for this very record.
 */
public class FileReferenceClient {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(FileReferenceClient.class);
    private static final String SERVICE = "records-service";
    private static final String PATH = "/api/v1/files/internal/";

    private final InternalServiceClient client;

    public FileReferenceClient(InternalServiceClient client) {
        this.client = client;
    }

    /** Attaches the file to the owner record; refused (422) if category, owner or organisation do not match. */
    public FileRef attach(Scope scope, UUID fileId, String category, UUID ownerId) {
        return attach(scope, fileId, category, ownerId, null);
    }

    /**
     * Links the file to the owner record (refused with 422 if category, owner or organisation do not match).
     * {@code subjectPatientId} names the patient a diagnostic attachment is about (null otherwise).
     *
     * <p>A database save and a call to another service can never be one transaction. So when this runs inside the
     * caller's transaction, the link is confirmed only after that transaction commits, and undone if it rolls back:
     * the file then waits for a retry (or the normal clean-up) instead of staying linked to nothing.
     */
    public FileRef attach(Scope scope, UUID fileId, String category, UUID ownerId, UUID subjectPatientId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("category", category);
        body.put("ownerId", ownerId);
        if (subjectPatientId != null) {
            body.put("subjectPatientId", subjectPatientId);
        }
        FileRef ref = client.post(SERVICE, PATH + fileId + "/attach", scope.tenantId(), scope.hospitalId(), null, body,
                new ParameterizedTypeReference<FileRef>() { });
        Runnable confirm = () -> ownerCall(scope, fileId, ownerId, "/confirm");
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        quietly(confirm, "confirm", fileId);
                    } else {
                        quietly(() -> ownerCall(scope, fileId, ownerId, "/release"), "undo", fileId);
                    }
                }
            });
        } else {
            quietly(confirm, "confirm", fileId);
        }
        return ref;
    }

    /**
     * The record no longer uses the file; it is kept for the retention period, then removed (never clinical files).
     * Inside a transaction this happens only after the commit, so a failed replacement keeps the previous file.
     */
    public void retire(Scope scope, UUID fileId, UUID ownerId) {
        if (fileId == null) {
            return;
        }
        Runnable retire = () -> ownerCall(scope, fileId, ownerId, "/retire");
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    quietly(retire, "retire", fileId);
                }
            });
        } else {
            retire.run();
        }
    }

    /**
     * The owning report was released: its attachments become visible to the patient in the MOMS Patient app.
     * Runs after the caller's commit when inside a transaction.
     */
    public void releaseToPatient(Scope scope, String category, UUID ownerId, UUID patientId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("category", category);
        body.put("ownerId", ownerId);
        body.put("patientId", patientId);
        Runnable call = () -> client.post(SERVICE, PATH + "release-to-patient", scope.tenantId(), scope.hospitalId(), null, body,
                new ParameterizedTypeReference<Map<String, Object>>() { });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    quietly(call, "release to patient", ownerId);
                }
            });
        } else {
            call.run();
        }
    }

    private void ownerCall(Scope scope, UUID fileId, UUID ownerId, String action) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ownerId", ownerId);
        client.post(SERVICE, PATH + fileId + action, scope.tenantId(), scope.hospitalId(), null, body,
                new ParameterizedTypeReference<Map<String, Object>>() { });
    }

    /** Follow-up calls after the save never fail the request; the storage overview reports links left unconfirmed. */
    private static void quietly(Runnable call, String what, UUID id) {
        try {
            call.run();
        } catch (RuntimeException ex) {
            LOG.warn("File {} could not be completed id={} cause={}", what, id, ex.getClass().getSimpleName());
        }
    }

    /**
     * For services that do not run the MOMS platform layer (administration, hospital, tenant): the same client, with a
     * signed service token and Eureka service discovery.
     */
    public static FileReferenceClient standalone(org.springframework.cloud.client.loadbalancer.LoadBalancerClient lb,
                                                 org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory requests,
                                                 String jwtSecret, String serviceName, String issuer) {
        var tokens = new com.tattvamedha.moms.common.security.ServiceTokenIssuer(jwtSecret, serviceName, issuer,
                java.util.List.of("moms-platform", "hospital-service", "tenant-service", "notification-service",
                        "department-service", "administration-service", "records-service"));
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(2)).version(java.net.http.HttpClient.Version.HTTP_1_1).build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(java.time.Duration.ofSeconds(10));
        var rest = org.springframework.web.client.RestClient.builder().requestFactory(factory)
                .requestInterceptor(new org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor(lb, requests))
                .build();
        return new FileReferenceClient(new InternalServiceClient(rest, tokens));
    }

    /** Relative, host-free address of a file's content (the portal and apps prefix their own API base). */
    public static String contentPath(UUID fileId) {
        return fileId == null ? null : "/api/v1/files/" + fileId + "/content";
    }

    public record FileRef(UUID id, String category, UUID ownerId, String originalFilename, String contentType,
                          long sizeBytes, String checksum, Integer imageWidth, Integer imageHeight, String status) {
    }
}
