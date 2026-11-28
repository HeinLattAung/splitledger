package com.splitledger.security;

import java.util.UUID;

/**
 * The principal placed in the security context for a request with a valid JWT.
 * Inject it into controllers with {@code @AuthenticationPrincipal}.
 */
public record AuthenticatedUser(UUID id, String email) {
}
