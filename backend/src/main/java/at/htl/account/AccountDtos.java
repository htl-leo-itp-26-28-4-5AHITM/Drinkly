package at.htl.account;

/** What the account endpoints send and receive. */
public final class AccountDtos {

    private AccountDtos() {
    }

    /**
     * The signed-in user. {@code name} is null until set during onboarding; {@code signInMethod} is how
     * this session signed in, since name and email can only be changed after signing in with email.
     */
    public record UserView(long id, String email, String name, SignInMethod signInMethod, boolean hasPassword) {

        public static UserView of(User user, SignInMethod signInMethod) {
            return new UserView(user.id, user.email, user.displayName, signInMethod, user.passwordHash != null);
        }
    }

    /** {@code suggestedName} comes from the sign-on provider and prefills onboarding. */
    public record AuthResponse(String token, UserView user, String suggestedName) {
    }

    public record Credentials(String email, String password) {
    }

    /** Fields left out stay as they are. */
    public record ProfileChange(String name, String email) {
    }

    public record PasswordChange(String currentPassword, String newPassword) {
    }
}
