package com.tattvamedha.moms.hospital.dto;

import java.util.List;

public record ModuleInfoResponse(String service, String purpose, List<String> developmentLayers) {}
