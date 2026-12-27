package com.smartparking.service;

import com.smartparking.exception.AuthenticationException;
import com.smartparking.model.User;
import com.smartparking.model.enums.UserRole;
import com.smartparking.repository.UserRepository;
import com.smartparking.util.PasswordHasher;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthServiceTest {

    @Test
    void loginShouldReturnGenericErrorWhenDisabledUserProvidesWrongPassword() {
        User disabledUser = new User(
                1L,
                "disabled_operator",
                PasswordHasher.hash("correct123"),
                "Disabled Operator",
                UserRole.OPERATOR,
                false,
                LocalDateTime.now()
        );
        AuthService authService = createAuthService(disabledUser);

        AuthenticationException exception = assertThrows(
                AuthenticationException.class,
                () -> authService.login("disabled_operator", "wrongPassword")
        );
        assertEquals("Invalid username or password.", exception.getMessage());
    }

    @Test
    void loginShouldReportDisabledAccountOnlyAfterPasswordMatches() {
        User disabledUser = new User(
                1L,
                "disabled_operator",
                PasswordHasher.hash("correct123"),
                "Disabled Operator",
                UserRole.OPERATOR,
                false,
                LocalDateTime.now()
        );
        AuthService authService = createAuthService(disabledUser);

        AuthenticationException exception = assertThrows(
                AuthenticationException.class,
                () -> authService.login("disabled_operator", "correct123")
        );
        assertEquals("Account is disabled. Please contact Facility Admin.", exception.getMessage());
    }

    @Test
    void loginShouldSucceedForActiveUserWithCorrectPassword() throws AuthenticationException {
        User activeAdmin = new User(
                1L,
                "admin",
                PasswordHasher.hash("admin123"),
                "Facility Admin",
                UserRole.ADMIN,
                true,
                LocalDateTime.now()
        );
        AuthService authService = createAuthService(activeAdmin);

        User authenticatedUser = authService.login(" admin ", "admin123");
        assertEquals("admin", authenticatedUser.getUsername());
        assertEquals(UserRole.ADMIN, authenticatedUser.getRole());
    }

    private AuthService createAuthService(User user) {
        Map<String, User> usersByUsername = Map.of(user.getUsername(), user);
        UserRepository repository = username -> Optional.ofNullable(usersByUsername.get(username));
        return new AuthService(repository);
    }
}
