package at.htl.account;

import at.htl.Failure;
import at.htl.account.AccountDtos.AuthResponse;
import at.htl.account.AccountDtos.Credentials;
import at.htl.account.AccountDtos.UserView;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Registering and signing in with email and password, and signing out. */
@Path("/auth")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AuthResource {

    @Inject
    Sessions sessions;

    @Inject
    CurrentUser currentUser;

    @POST
    @Path("/register")
    @Transactional
    public Response register(Credentials credentials) {
        if (credentials == null) {
            throw Failure.badRequest("Email and password are required.");
        }
        String email = Accounts.normalizeEmail(credentials.email());
        String password = Accounts.validPassword(credentials.password());
        Accounts.requireUnusedEmail(email);

        User user = Accounts.newUser(email, Passwords.hash(password));
        user.persist();
        String token = sessions.start(user, SignInMethod.EMAIL);
        return Response.status(Response.Status.CREATED)
                .entity(new AuthResponse(token, UserView.of(user, SignInMethod.EMAIL), null))
                .build();
    }

    /** A guest account with only a name, set during onboarding; this session is the only way into it. */
    @POST
    @Path("/guest")
    @Transactional
    public Response guest() {
        User user = Accounts.newUser(null, null);
        user.guest = true;
        user.persist();
        String token = sessions.start(user, SignInMethod.GUEST);
        return Response.status(Response.Status.CREATED)
                .entity(new AuthResponse(token, UserView.of(user, SignInMethod.GUEST), null))
                .build();
    }

    @POST
    @Path("/login")
    @Transactional
    public AuthResponse login(Credentials credentials) {
        if (credentials == null || credentials.email() == null || credentials.password() == null) {
            throw Failure.badRequest("Email and password are required.");
        }
        User user = User.findByEmail(credentials.email().trim().toLowerCase(java.util.Locale.ROOT)).orElse(null);
        // Also checked when the user is unknown, so the answer takes as long either way
        boolean matches = Passwords.verify(credentials.password(), user != null ? user.passwordHash : null);
        if (user == null || !matches) {
            throw Failure.of(Response.Status.UNAUTHORIZED, "Wrong email or password.");
        }
        String token = sessions.start(user, SignInMethod.EMAIL);
        return new AuthResponse(token, UserView.of(user, SignInMethod.EMAIL), null);
    }

    @POST
    @Path("/logout")
    @SignedIn
    public Response logout() {
        sessions.end(currentUser.sessionId());
        return Response.noContent().build();
    }
}
