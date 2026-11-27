package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.UserConsent;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserConsentRepository extends JpaRepository<UserConsent, UUID> { }
