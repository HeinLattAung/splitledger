package com.splitledger.common.idempotency;

import java.time.Duration;
import java.util.Optional;

/**
 * Atomic key/value operations the idempotency filter needs. Values are opaque strings;
 * every write is conditional so two requests can never both own a key.
 */
public interface IdempotencyStore {

    /** Stores {@code value} only if {@code key} is absent. Returns true if this caller now owns the key. */
    boolean reserve(String key, String value, Duration ttl);

    Optional<String> get(String key);

    /** Replaces the value only if it still equals {@code expected}. Returns true if replaced. */
    boolean complete(String key, String expected, String newValue, Duration ttl);

    /** Deletes the key only if its value still equals {@code expected}. */
    void release(String key, String expected);
}
