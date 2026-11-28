package com.splitledger.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.auth.dto.AuthResponse;
import com.splitledger.auth.dto.LoginRequest;
import com.splitledger.auth.dto.RegisterRequest;
import com.splitledger.common.error.DuplicateResourceException;
import com.splitledger.security.JwtProperties;
import com.splitledger.security.JwtService;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    // Low cost factor keeps the test fast; production uses the default (10).
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final JwtService jwtService = new JwtService(new JwtProperties(
            "ueAI5a/riNxqjhOntV9U87BdtABhdxzw9qqBObBcOdWaWLWtnPTTcNc2Z/TZLxRq", Duration.ofHours(1), "splitledger"));

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    @Test
    void registerStoresBcryptHashAndNormalizedEmail() {
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        AuthResponse response = authService.register(
                new RegisterRequest("  Alice@Example.com ", "s3cret-pass", "Alice Doe", "EUR"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        User user = saved.getValue();
        assertThat(user.getEmail()).isEqualTo("alice@example.com");
        assertThat(user.getPasswordHash()).isNotEqualTo("s3cret-pass").startsWith("$2");
        assertThat(passwordEncoder.matches("s3cret-pass", user.getPasswordHash())).isTrue();
        assertThat(user.getDefaultCurrency()).isEqualTo("EUR");

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(jwtService.parseToken(response.token())).isPresent();
        assertThat(response.user().fullName()).isEqualTo("Alice Doe");
    }

    @Test
    void registerRejectsExistingEmail() {
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("alice@example.com", "s3cret-pass", "Alice", "USD")))
                .isInstanceOf(DuplicateResourceException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void loginWithCorrectPasswordReturnsToken() {
        User user = withId(new User("bob@example.com", "Bob", passwordEncoder.encode("right-pass"), "USD"));
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(user));

        AuthResponse response = authService.login(new LoginRequest("Bob@example.com", "right-pass"));

        assertThat(jwtService.parseToken(response.token()))
                .hasValueSatisfying(principal -> assertThat(principal.id()).isEqualTo(user.getId()));
    }

    @Test
    void loginWithWrongPasswordFails() {
        User user = withId(new User("bob@example.com", "Bob", passwordEncoder.encode("right-pass"), "USD"));
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("bob@example.com", "wrong-pass")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void loginWithUnknownEmailFailsWithSameError() {
        when(userRepository.findByEmailIgnoreCase("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "whatever")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid email or password.");
    }

    private static User withId(User user) {
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
}
