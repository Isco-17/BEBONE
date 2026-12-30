package com.bebone.security;

import java.util.regex.Pattern;

public final class PasswordPolicy {
    private static final Pattern UPPER = Pattern.compile(".*[A-Z].*");
    private static final Pattern LOWER = Pattern.compile(".*[a-z].*");
    private static final Pattern DIGIT = Pattern.compile(".*[0-9].*");
    private static final Pattern WHITESPACE = Pattern.compile(".*\\s.*");

    private PasswordPolicy() {}

    public static void validate(String password) {
        if (password == null || password.length() < 12 || password.length() > 72) {
            throw new IllegalArgumentException("Password must be between 12 and 72 characters");
        }
        if (WHITESPACE.matcher(password).matches()) {
            throw new IllegalArgumentException("Password must not contain whitespace");
        }
        if (!UPPER.matcher(password).matches() || !LOWER.matcher(password).matches()
                || !DIGIT.matcher(password).matches()) {
            throw new IllegalArgumentException("Password must include uppercase, lowercase and numeric characters");
        }
    }
}
