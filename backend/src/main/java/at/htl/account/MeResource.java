package at.htl.account;

import at.htl.Failure;
import at.htl.account.AccountDtos.PasswordChange;
import at.htl.account.AccountDtos.ProfileChange;
import at.htl.account.AccountDtos.UserView;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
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
     * Name and email can only be changed after signing in with email. The one exception is the
     * name right after signing up with a provider, which onboarding sets once.
     */
    @PATCH
    @Transactional
    public UserView update(ProfileChange change) {
        User user = currentUser.load();
        boolean viaEmail = currentUser.signInMethod() == SignInMethod.EMAIL;
        if (change == null) {
            return UserView.of(user, currentUser.signInMethod());
        }
        if (change.name() != null) {
            if (!viaEmail && user.displayName != null) {
                throw Failure.of(Response.Status.FORBIDDEN, "Sign in with your email to change your name.");
            }
            user.displayName = Accounts.validName(change.name());
        }
        if (change.email() != null) {
            if (!viaEmail) {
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
}
