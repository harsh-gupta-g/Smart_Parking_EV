package com.smartparking.service;

import com.smartparking.exception.AuthenticationException;
import com.smartparking.model.User;
import com.smartparking.repository.UserRepository;
import com.smartparking.util.PasswordHasher;

import java.util.Objects;

public class AuthService {

    private final UserRepository userRepository;

    public AuthService(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(userRepository, "UserRepository must not be null");
    }

    public User login(String username, String rawPassword) throws AuthenticationException {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isEmpty()) {
            throw new AuthenticationException("Username and password are required.");
        }

        User user = userRepository.findByUsername(username.trim())
                .orElseThrow(() -> new AuthenticationException("Invalid username or password."));

        if (!user.isActive()) {
            throw new AuthenticationException("Account is disabled. Please contact Facility Admin.");
        }

        if (!PasswordHasher.verify(rawPassword, user.getPasswordHash())) {
            throw new AuthenticationException("Invalid username or password.");
        }

        return user;
    }
}
