package com.smartparking.util;

import java.io.Console;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Scanner;

public final class ConsoleInput {

    private final Scanner scanner;

    public ConsoleInput(Scanner scanner) {
        this.scanner = scanner;
    }

    public String readLine(String prompt) {
        System.out.print(prompt);
        return scanner.nextLine().trim();
    }

    public String readNonEmptyString(String prompt) {
        while (true) {
            String inputValue = readLine(prompt);
            if (!inputValue.isEmpty()) {
                return inputValue;
            }
            System.out.println("Input cannot be empty. Please try again.");
        }
    }

    public String readNonEmptyPassword(String prompt) {
        Console systemConsole = System.console();
        if (systemConsole == null) {
            return readNonEmptyString(prompt);
        }
        while (true) {
            char[] passwordCharacters = systemConsole.readPassword("%s", prompt);
            if (passwordCharacters == null) {
                return readNonEmptyString(prompt);
            }
            String enteredPassword = new String(passwordCharacters).trim();
            Arrays.fill(passwordCharacters, ' ');
            if (!enteredPassword.isEmpty()) {
                return enteredPassword;
            }
            System.out.println("Input cannot be empty. Please try again.");
        }
    }

    public int readIntInRange(String prompt, int minimumValue, int maximumValue) {
        while (true) {
            String rawInput = readLine(prompt);
            try {
                int parsedInteger = Integer.parseInt(rawInput);
                if (parsedInteger >= minimumValue && parsedInteger <= maximumValue) {
                    return parsedInteger;
                }
                System.out.printf("Please enter a number between %d and %d.%n", minimumValue, maximumValue);
            } catch (NumberFormatException numberFormatException) {
                System.out.println("Invalid number format. Please enter digits only.");
            }
        }
    }

    public BigDecimal readPositiveDecimal(String prompt) {
        while (true) {
            String rawInput = readLine(prompt);
            try {
                BigDecimal decimalValue = new BigDecimal(rawInput);
                if (decimalValue.compareTo(BigDecimal.ZERO) > 0) {
                    return decimalValue;
                }
                System.out.println("Value must be greater than zero.");
            } catch (NumberFormatException numberFormatException) {
                System.out.println("Invalid decimal number. Example: 7.0 or 50.0");
            }
        }
    }

    public BigDecimal readOptionalNonNegativeDecimal(String prompt) {
        while (true) {
            String rawInput = readLine(prompt);
            if (rawInput.isEmpty()) {
                return null;
            }
            try {
                BigDecimal decimalValue = new BigDecimal(rawInput);
                if (decimalValue.compareTo(BigDecimal.ZERO) >= 0) {
                    return decimalValue;
                }
                System.out.println("Value cannot be negative.");
            } catch (NumberFormatException numberFormatException) {
                System.out.println("Invalid decimal number. Example: 18.5 (or press Enter to auto-estimate)");
            }
        }
    }

    public BigDecimal readNonNegativeDecimalOrDefault(String prompt, BigDecimal defaultValue) {
        BigDecimal enteredValue = readOptionalNonNegativeDecimal(prompt);
        return enteredValue != null ? enteredValue : defaultValue;
    }

    public int readIntInRangeOrDefault(String prompt, int minimumValue, int maximumValue, int defaultValue) {
        while (true) {
            String rawInput = readLine(prompt);
            if (rawInput.isEmpty()) {
                return defaultValue;
            }
            try {
                int parsedInteger = Integer.parseInt(rawInput);
                if (parsedInteger >= minimumValue && parsedInteger <= maximumValue) {
                    return parsedInteger;
                }
                System.out.printf("Please enter a number between %d and %d.%n", minimumValue, maximumValue);
            } catch (NumberFormatException numberFormatException) {
                System.out.println("Invalid number format. Please enter digits only.");
            }
        }
    }

    public LocalDate readDateOrDefault(String prompt, LocalDate defaultDate) {
        while (true) {
            String rawInput = readLine(prompt);
            if (rawInput.isEmpty()) {
                return defaultDate;
            }
            try {
                return LocalDate.parse(rawInput);
            } catch (DateTimeParseException dateParseException) {
                System.out.println("Invalid date format. Please use YYYY-MM-DD (e.g., 2026-12-19).");
            }
        }
    }

    public boolean readYesNo(String prompt) {
        while (true) {
            String normalizedResponse = readLine(prompt).toUpperCase();
            if ("Y".equals(normalizedResponse) || "YES".equals(normalizedResponse)) {
                return true;
            }
            if ("N".equals(normalizedResponse) || "NO".equals(normalizedResponse)) {
                return false;
            }
            System.out.println("Please enter Y or N.");
        }
    }
}
