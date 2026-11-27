package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.LoginIdentifierType;

/** Account plus the exact identifier type used by the caller. */
public record ResolvedUserIdentity(
        UserAccount user,
        LoginIdentifierType identifierType) { }
