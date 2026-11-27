package com.tattvamedha.moms.common.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.common.exception.MomsException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

/** Another service's business answer reaches the user; technical text and internal service names never do. */
class DownstreamErrorTranslationTest {

    static HttpClientErrorException error(HttpStatus status, String body) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(),
                body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }

    @Test
    void businessRejectionKeepsTheOwningServicesCodeAndMessage() {
        MomsException e = InternalServiceClient.translate("appointment-service", HttpStatus.UNPROCESSABLE_ENTITY,
                error(HttpStatus.UNPROCESSABLE_ENTITY, "{\"code\":\"APPOINTMENT_NOT_OPEN\",\"message\":\"This appointment is cancelled.\"}"));
        assertThat(e.getStatus().value()).isEqualTo(422);
        assertThat(e.getCode()).isEqualTo("APPOINTMENT_NOT_OPEN");
        assertThat(e.getMessage()).isEqualTo("This appointment is cancelled.");
    }

    @Test
    void technicalTextIsReplaced() {
        MomsException e = InternalServiceClient.translate("billing-service", HttpStatus.CONFLICT,
                error(HttpStatus.CONFLICT, "{\"code\":\"X\",\"detail\":\"ERROR: duplicate key value violates unique constraint uk_x\"}"));
        assertThat(e.getMessage()).doesNotContain("duplicate key").doesNotContain("billing-service");
        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        MomsException notJson = InternalServiceClient.translate("billing-service", HttpStatus.BAD_REQUEST, error(HttpStatus.BAD_REQUEST, "<html>"));
        assertThat(notJson.getCode()).isEqualTo("DOWNSTREAM_REJECTED");
    }

    @Test
    void outagesNameTheModuleNotTheService() {
        MomsException e = InternalServiceClient.translate("healthcare-consumer-service", HttpStatus.BAD_GATEWAY, error(HttpStatus.BAD_GATEWAY, ""));
        assertThat(e.getMessage()).isEqualTo("Patient records is temporarily unavailable. Please try again shortly.");
        assertThat(InternalServiceClient.translate("billing-service", HttpStatus.FORBIDDEN, error(HttpStatus.FORBIDDEN, "")).getMessage())
                .doesNotContain("authorization").doesNotContain("service");
        assertThat(InternalServiceClient.friendly("laboratory-service")).isEqualTo("Laboratory");
    }
}
