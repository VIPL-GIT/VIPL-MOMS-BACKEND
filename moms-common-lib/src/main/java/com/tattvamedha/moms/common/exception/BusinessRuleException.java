package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** The request is well-formed but violates a business rule. */
public class BusinessRuleException extends MomsException {

    public BusinessRuleException(String code, String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, code, message);
    }
}
