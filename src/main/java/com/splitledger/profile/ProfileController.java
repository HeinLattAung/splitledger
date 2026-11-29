package com.splitledger.profile;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.auth.dto.AuthResponse;
import com.splitledger.auth.dto.UserResponse;
import com.splitledger.profile.dto.ChangePasswordRequest;
import com.splitledger.profile.dto.UpdateProfileRequest;
import com.splitledger.security.AuthenticatedUser;

import jakarta.validation.Valid;

/** The signed-in user's own profile. */
@RestController
@RequestMapping("/api/me")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public UserResponse get(@AuthenticationPrincipal AuthenticatedUser caller) {
        return profileService.get(caller.id());
    }

    /** Returns a fresh session (token and user), since the token carries the email. */
    @PutMapping
    public AuthResponse update(@AuthenticationPrincipal AuthenticatedUser caller,
                               @Valid @RequestBody UpdateProfileRequest request) {
        return profileService.update(caller.id(), request);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal AuthenticatedUser caller,
                               @Valid @RequestBody ChangePasswordRequest request) {
        profileService.changePassword(caller.id(), request);
    }
}
