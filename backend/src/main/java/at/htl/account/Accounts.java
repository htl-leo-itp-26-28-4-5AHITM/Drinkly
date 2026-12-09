package at.htl.account;

import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

import at.htl.Failure;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Response;

/** Creating accounts and checking what people type in. */
@ApplicationScoped
public class Accounts {

    public static final int MAX_NAME_LENGTH = 40;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** Lower-cased and trimmed, or a 400 when it doesn't look like an email address. */
    public static String normalizeEmail(String email) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !EMAIL.matcher(normalized).matches()) {
            throw Failure.badRequest("Please enter a valid email address.");
        }
        return normalized;
    }

    public static String validName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw Failure.badRequest("Please enter a name.");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw Failure.badRequest("Please use at most " + MAX_NAME_LENGTH + " characters.");
        }
        return trimmed;
    }

    public static String validPassword(String password) {
        if (password == null || password.length() < Passwords.MIN_LENGTH) {
            throw Failure.badRequest("Your password needs at least " + Passwords.MIN_LENGTH + " characters.");
        }
        if (password.length() > Passwords.MAX_LENGTH) {
            throw Failure.badRequest("Please use at most " + Passwords.MAX_LENGTH + " characters.");
        }
        return password;
    }

    public static void requireUnusedEmail(String email) {
        if (User.findByEmail(email).isPresent()) {
            throw Failure.of(Response.Status.CONFLICT, "There's already an account with this email.");
        }
    }

    /** A new, not yet persisted user. */
    public static User newUser(String email, String passwordHash) {
        User user = new User();
        user.email = email;
        user.passwordHash = passwordHash;
        user.createdAt = Instant.now();
        return user;
    }
}
