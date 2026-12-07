package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.common.exception.MomsException;
import org.springframework.http.HttpStatus;

final class LicensingErrors {
    private LicensingErrors() {
    }

    static MomsException conflict(String code, String message) {
        return new MomsException(HttpStatus.CONFLICT, code, message);
    }

    static MomsException invalid(String code, String message) {
        return new MomsException(HttpStatus.BAD_REQUEST, code, message);
    }

    static MomsException notFound(String code, String message) {
        return new MomsException(HttpStatus.NOT_FOUND, code, message);
    }

    static MomsException forbidden(String message) {
        return new MomsException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", message);
    }
}
