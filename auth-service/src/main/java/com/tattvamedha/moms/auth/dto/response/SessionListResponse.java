package com.tattvamedha.moms.auth.dto.response;

import java.util.List;

public record SessionListResponse(long activeSessionCount, int maximumAllowedSessions,
                                  List<SessionResponse> sessions) { }
