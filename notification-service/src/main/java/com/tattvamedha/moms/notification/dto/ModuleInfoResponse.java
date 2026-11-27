package com.tattvamedha.moms.notification.dto;

import java.util.List;

public record ModuleInfoResponse(String service, String purpose, List<String> channels, List<String> layers) {
}
