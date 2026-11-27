package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.PasswordCredential;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PasswordCredentialRepository extends JpaRepository<PasswordCredential, UUID> {
    Optional<PasswordCredential> findByUserAccountId(UUID userAccountId);
}
