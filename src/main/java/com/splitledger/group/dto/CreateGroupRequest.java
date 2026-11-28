package com.splitledger.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param currency optional; defaults to the creator's default currency
 */
public record CreateGroupRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description,
        @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter ISO-4217 code, e.g. USD") String currency) {
}
