package com.tattvamedha.moms.common.web;

import org.slf4j.MDC;

/** Access to the per-request correlation / trace identifier stored in the SLF4J MDC. */
public final class TraceContext {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    private TraceContext() {
    }

    public static String currentTraceId() {
        return MDC.get(MDC_KEY);
    }
}
