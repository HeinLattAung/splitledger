package com.splitledger.profile.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /api/me}. Changing the email needs {@code currentPassword}, because the email is
 * what you sign in with; the name and usual currency don't.
 */
public record UpdateProfileRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter ISO-4217 code, e.g. USD")
        String defaultCurrency,
        @Size(max = 72) String currentPassword) {
}
