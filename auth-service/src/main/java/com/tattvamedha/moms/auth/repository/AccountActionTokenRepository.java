package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.AccountActionToken;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountActionTokenRepository extends JpaRepository<AccountActionToken, UUID> {
    Optional<AccountActionToken> findByTokenHash(String tokenHash);
    List<AccountActionToken> findAllByUserAccountIdAndPurposeAndStatus(
            UUID userAccountId, ActionTokenPurpose purpose, ActionTokenStatus status);
}
