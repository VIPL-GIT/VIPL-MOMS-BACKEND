package com.tattvamedha.moms.common.reference;

import java.util.UUID;

/** Asks one service how many of its rows still point at a record. Fails (throws) rather than guessing zero. */
@FunctionalInterface
public interface ReferenceCounter {
    long count(ReferenceChecker.Remote remote, UUID id, UUID tenantId, UUID hospitalId);
}
