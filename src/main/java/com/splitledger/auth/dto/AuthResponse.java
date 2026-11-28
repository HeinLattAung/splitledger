package com.splitledger.auth.dto;

/**
 * @param token     the JWT to send as {@code Authorization: Bearer <token>}
 * @param tokenType always "Bearer"
 * @param expiresIn token lifetime in seconds
 * @param user      the authenticated user
 */
public record AuthResponse(String token, String tokenType, long expiresIn, UserResponse user) {
}
