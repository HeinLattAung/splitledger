package com.splitledger.common.idempotency;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Thread-safe stand-in for Redis with the same conditional semantics, plus an outage switch. */
class InMemoryIdempotencyStore implements IdempotencyStore {

    private record Entry(String value, Instant expiresAt) {
        boolean expired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final AtomicBoolean down = new AtomicBoolean();

    void setDown(boolean value) {
        down.set(value);
    }

    void clear() {
        entries.clear();
    }

    int size() {
        return entries.size();
    }

    private void checkUp() {
        if (down.get()) {
            throw new IllegalStateException("store is down");
        }
    }

    @Override
    public boolean reserve(String key, String value, Duration ttl) {
        checkUp();
        Entry fresh = new Entry(value, Instant.now().plus(ttl));
        Entry result = entries.compute(key, (k, current) -> current == null || current.expired() ? fresh : current);
        return result == fresh;
    }

    @Override
    public Optional<String> get(String key) {
        checkUp();
        Entry entry = entries.get(key);
        return entry == null || entry.expired() ? Optional.empty() : Optional.of(entry.value());
    }

    @Override
    public boolean complete(String key, String expected, String newValue, Duration ttl) {
        checkUp();
        Entry replacement = new Entry(newValue, Instant.now().plus(ttl));
        Entry result = entries.computeIfPresent(key, (k, current) ->
                current.value().equals(expected) && !current.expired() ? replacement : current);
        return result == replacement;
    }

    @Override
    public void release(String key, String expected) {
        checkUp();
        entries.computeIfPresent(key, (k, current) -> current.value().equals(expected) ? null : current);
    }
}
