package com.tattvamedha.moms.auth.service;

import java.util.Set;
import java.util.UUID;

public interface AuthorityService {
    Set<String> resolve(UUID userId);
}
