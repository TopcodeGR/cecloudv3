package gr.cecloud.security;

import gr.cecloud.common.Errors;

import java.util.Locale;

/** Baseline policy for passwords set in the new app. Imported legacy hashes are kept as they are. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;

    private PasswordPolicy() {
    }

    public static void check(String username, String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw Errors.rule("user.passwordTooShort");
        }
        if (username != null && !username.isBlank()
                && password.toLowerCase(Locale.ROOT).contains(username.trim().toLowerCase(Locale.ROOT))) {
            throw Errors.rule("user.passwordContainsUsername");
        }
    }
}
