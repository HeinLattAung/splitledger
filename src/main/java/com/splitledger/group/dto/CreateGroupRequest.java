package com.splitledger.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param currency optional; defaults to the creator's default currency
 * @param icon     optional; one of {@link #ICONS}. Without it the app picks an icon from the name.
 */
public record CreateGroupRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description,
        @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter ISO-4217 code, e.g. USD") String currency,
        @Pattern(regexp = ICONS, message = "must be one of trip, home, food, sport, friends, event, work, other")
        String icon) {

    /** The icons the app can draw. */
    public static final String ICONS = "^(trip|home|food|sport|friends|event|work|other)$";

    public CreateGroupRequest(String name, String description, String currency) {
        this(name, description, currency, null);
    }
}
