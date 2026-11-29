package com.splitledger.profile;

import java.util.Locale;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.auth.dto.AuthResponse;
import com.splitledger.auth.dto.UserResponse;
import com.splitledger.common.error.DuplicateResourceException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.profile.dto.ChangePasswordRequest;
import com.splitledger.profile.dto.UpdateProfileRequest;
import com.splitledger.security.JwtService;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

/** The signed-in user's own account: name, email, usual currency and password. */
@Service
public class ProfileService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public ProfileService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID userId) {
        return UserResponse.from(find(userId));
    }

    /**
     * Saves the profile and returns a fresh session, because the token carries the email.
     * A new email must be free and needs the current password.
     */
    @Transactional
    public AuthResponse update(UUID userId, UpdateProfileRequest request) {
        User user = find(userId);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (!email.equals(user.getEmail())) {
            requirePassword(user, request.currentPassword(), "is needed to change your email");
            if (users.existsByEmailIgnoreCase(email)) {
                throw new DuplicateResourceException("An account with this email already exists.");
            }
            user.setEmail(email);
        }
        user.setDisplayName(request.fullName().trim());
        user.setDefaultCurrency(request.defaultCurrency());
        users.saveAndFlush(user);
        return new AuthResponse(jwtService.issueToken(user.getId(), user.getEmail()), "Bearer",
                jwtService.getExpiration().toSeconds(), UserResponse.from(user));
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = find(userId);
        requirePassword(user, request.currentPassword(), "is incorrect");
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        users.saveAndFlush(user);
    }

    private void requirePassword(User user, String password, String messageIfMissing) {
        if (password == null || password.isEmpty()) {
            throw new WrongPasswordException(messageIfMissing);
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new WrongPasswordException("is incorrect");
        }
    }

    private User find(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("Authenticated user no longer exists."));
    }
}
