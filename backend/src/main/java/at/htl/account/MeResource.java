package at.htl.account;

import at.htl.Failure;
import at.htl.account.AccountDtos.PasswordChange;
import at.htl.account.AccountDtos.ProfileChange;
import at.htl.account.AccountDtos.UserView;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** The signed-in user's own account. */
@Path("/me")
@SignedIn
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MeResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    Sessions sessions;

    @GET
    public UserView get() {
        return UserView.of(currentUser.load(), currentUser.signInMethod());
    }

    /**
     * The name can always be changed. The email only after signing in with email: after Google, Discord
     * or Facebook, it is the one the provider confirmed.
     */
    @PATCH
    @Transactional
    public UserView update(ProfileChange change) {
        User user = currentUser.load();
        if (change == null) {
            return UserView.of(user, currentUser.signInMethod());
        }
        if (change.name() != null) {
            user.displayName = Accounts.validName(change.name());
        }
        if (change.email() != null) {
            if (currentUser.signInMethod() != SignInMethod.EMAIL) {
                throw Failure.of(Response.Status.FORBIDDEN, "Sign in with your email to change it.");
            }
            String email = Accounts.normalizeEmail(change.email());
            if (!email.equals(user.email)) {
                Accounts.requireUnusedEmail(email);
                user.email = email;
            }
        }
        return UserView.of(user, currentUser.signInMethod());
    }

    /** Needs the current password; signs out all other devices. */
    @PUT
    @Path("/password")
    @Transactional
    public Response changePassword(PasswordChange change) {
        User user = currentUser.load();
        if (user.passwordHash == null) {
            throw Failure.badRequest("This account signs in with Google, Discord or Facebook and has no password.");
        }
        if (change == null || change.currentPassword() == null
                || !Passwords.verify(change.currentPassword(), user.passwordHash)) {
            throw Failure.of(Response.Status.FORBIDDEN, "Your current password is wrong.");
        }
        user.passwordHash = Passwords.hash(Accounts.validPassword(change.newPassword()));
        sessions.endAllExcept(user.id, currentUser.sessionId());
        return Response.noContent().build();
    }

    /**
     * Deletes the account for good: drinks, bottle names, linked provider accounts and the sessions on
     * every device go with it (the foreign keys cascade).
     */
    @DELETE
    @Transactional
    public Response delete() {
        User.delete("id", currentUser.load().id);
        return Response.noContent().build();
    }
}
