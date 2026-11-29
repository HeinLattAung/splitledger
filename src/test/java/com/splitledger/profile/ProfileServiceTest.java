package com.splitledger.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.auth.dto.AuthResponse;
import com.splitledger.common.error.DuplicateResourceException;
import com.splitledger.profile.dto.ChangePasswordRequest;
import com.splitledger.profile.dto.UpdateProfileRequest;
import com.splitledger.security.JwtService;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder(4);

    @Mock
    private UserRepository users;
    @Mock
    private JwtService jwtService;

    private ProfileService profileService;
    private User hein;

    @BeforeEach
    void setUp() {
        profileService = new ProfileService(users, ENCODER, jwtService);
        hein = new User("hein@example.com", "Hein", ENCODER.encode("old-password"), "EUR");
        ReflectionTestUtils.setField(hein, "id", UUID.randomUUID());
        when(users.findById(hein.getId())).thenReturn(Optional.of(hein));
    }

    private void tokensIssued() {
        when(jwtService.issueToken(any(), anyString())).thenReturn("token");
        when(jwtService.getExpiration()).thenReturn(Duration.ofHours(1));
    }

    @Test
    void nameAndCurrencyChangeWithoutAPassword() {
        tokensIssued();

        AuthResponse response = profileService.update(hein.getId(),
                new UpdateProfileRequest("  Hein Latt Aung ", "hein@example.com", "THB", null));

        assertThat(response.user().fullName()).isEqualTo("Hein Latt Aung");
        assertThat(response.user().defaultCurrency()).isEqualTo("THB");
        assertThat(response.token()).isEqualTo("token");
    }

    @Test
    void aNewEmailNeedsTheCurrentPassword() {
        assertThatThrownBy(() -> profileService.update(hein.getId(),
                new UpdateProfileRequest("Hein", "new@example.com", "EUR", null)))
                .isInstanceOf(WrongPasswordException.class);
        assertThatThrownBy(() -> profileService.update(hein.getId(),
                new UpdateProfileRequest("Hein", "new@example.com", "EUR", "wrong-password")))
                .isInstanceOf(WrongPasswordException.class);
        assertThat(hein.getEmail()).isEqualTo("hein@example.com");
    }

    @Test
    void aNewEmailIsSavedLowercaseWithANewToken() {
        tokensIssued();
        when(users.existsByEmailIgnoreCase("new@example.com")).thenReturn(false);

        AuthResponse response = profileService.update(hein.getId(),
                new UpdateProfileRequest("Hein", " New@Example.com ", "EUR", "old-password"));

        assertThat(response.user().email()).isEqualTo("new@example.com");
        verify(jwtService).issueToken(hein.getId(), "new@example.com");
    }

    @Test
    void anEmailThatIsTakenIsRefused() {
        when(users.existsByEmailIgnoreCase("mai@example.com")).thenReturn(true);

        assertThatThrownBy(() -> profileService.update(hein.getId(),
                new UpdateProfileRequest("Hein", "mai@example.com", "EUR", "old-password")))
                .isInstanceOf(DuplicateResourceException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void thePasswordChangesOnlyWithTheRightCurrentOne() {
        assertThatThrownBy(() -> profileService.changePassword(hein.getId(),
                new ChangePasswordRequest("wrong-password", "new-password")))
                .isInstanceOf(WrongPasswordException.class);

        profileService.changePassword(hein.getId(), new ChangePasswordRequest("old-password", "new-password"));

        assertThat(ENCODER.matches("new-password", hein.getPasswordHash())).isTrue();
    }
}
