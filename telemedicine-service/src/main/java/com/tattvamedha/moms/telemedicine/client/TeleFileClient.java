package com.tattvamedha.moms.telemedicine.client;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * Reads store-and-forward files from the central file store (records-service). The file store does not let staff
 * open these files directly: telemedicine-service decides who may see the referral, then reads the bytes here.
 */
@Component
public class TeleFileClient {

    public static final String CATEGORY = "TELE_ATTACHMENT";

    private final InternalServiceClient client;

    public TeleFileClient(InternalServiceClient client) {
        this.client = client;
    }

    public byte[] content(UUID tenantId, UUID hospitalId, UUID fileId, UUID referralId) {
        return client.getOptional("records-service", "/api/v1/files/internal/" + fileId + "/content?category=" + CATEGORY
                                + "&ownerId=" + referralId, tenantId, hospitalId, new ParameterizedTypeReference<byte[]>() { })
                .orElseThrow(() -> new ResourceNotFoundException("FILE_NOT_AVAILABLE", "The requested file is no longer available."));
    }
}
