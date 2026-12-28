package com.smartparking.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    @Test
    void hashAndVerifyShouldSucceedForCorrectPassword() {
        String passwordHash = PasswordHasher.hash("admin123");
        assertTrue(PasswordHasher.verify("admin123", passwordHash));
    }

    @Test
    void verifyShouldFailForWrongPassword() {
        String passwordHash = PasswordHasher.hash("admin123");
        assertFalse(PasswordHasher.verify("wrongPassword", passwordHash));
    }

    @Test
    void hashingSamePasswordTwiceUsesDifferentSalts() {
        String firstHash = PasswordHasher.hash("oper123");
        String secondHash = PasswordHasher.hash("oper123");
        assertNotEquals(firstHash, secondHash);
        assertTrue(PasswordHasher.verify("oper123", firstHash));
        assertTrue(PasswordHasher.verify("oper123", secondHash));
    }

    @Test
    void hashShouldRejectEmptyPassword() {
        assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(""));
    }

    @Test
    void verifyShouldReturnFalseForMalformedHash() {
        assertFalse(PasswordHasher.verify("admin123", "not-a-valid-hash"));
        assertFalse(PasswordHasher.verify("admin123", null));
    }
}
