package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** A workflow action is not allowed from the record's current state. */
public class InvalidStateTransitionException extends MomsException {

    public InvalidStateTransitionException(String message) {
        super(HttpStatus.CONFLICT, "INVALID_WORKFLOW_TRANSITION", message);
    }

    public InvalidStateTransitionException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
