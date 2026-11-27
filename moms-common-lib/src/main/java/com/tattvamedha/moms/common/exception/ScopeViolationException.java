package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** Tenant / hospital / clinical-privilege boundary violation. */
public class ScopeViolationException extends MomsException {

    public ScopeViolationException(String code, String message) {
        super(HttpStatus.FORBIDDEN, code, message);
    }
}
