package com.splitledger.auth.dto;

import java.util.UUID;

import com.splitledger.user.User;

public record UserResponse(UUID id, String email, String fullName, String defaultCurrency) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getDefaultCurrency());
    }
}
