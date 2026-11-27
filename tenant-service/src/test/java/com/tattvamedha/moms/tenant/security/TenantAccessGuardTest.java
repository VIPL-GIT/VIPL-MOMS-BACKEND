package com.tattvamedha.moms.tenant.security;

import static org.junit.jupiter.api.Assertions.*;
import com.tattvamedha.moms.tenant.exception.ForbiddenOperationException;
import java.util.*;
import org.junit.jupiter.api.Test;

class TenantAccessGuardTest {
 private final TenantAccessGuard guard = new TenantAccessGuard();

 @Test void primeCanAccessAnyTenant() {
  guard.requireTenantScope(new CurrentActor(UUID.randomUUID(), null, null, true, Set.of()),
                           UUID.randomUUID());
 }

 @Test void tenantAdministratorCanAccessOwnTenantOnly() {
  UUID tenantId=UUID.randomUUID();
  CurrentActor actor=new CurrentActor(UUID.randomUUID(),tenantId,null,false,Set.of("tenant.read"));
  guard.requireTenantScope(actor,tenantId);
  assertThrows(ForbiddenOperationException.class,
      ()->guard.requireTenantScope(actor,UUID.randomUUID()));
 }
}
