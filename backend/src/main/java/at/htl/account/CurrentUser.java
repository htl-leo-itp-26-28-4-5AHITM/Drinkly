package at.htl.account;

import jakarta.enterprise.context.RequestScoped;

/** The session of the request, filled in by {@link SignedInFilter} for {@link SignedIn} endpoints. */
@RequestScoped
public class CurrentUser {

    private long userId;
    private long sessionId;
    private SignInMethod signInMethod;

    void set(Session session) {
        userId = session.user.id;
        sessionId = session.id;
        signInMethod = session.signInMethod;
    }

    public long userId() {
        return userId;
    }

    public long sessionId() {
        return sessionId;
    }

    public SignInMethod signInMethod() {
        return signInMethod;
    }

    /** Loads the user in the current transaction, so changes to it are saved. */
    public User load() {
        return User.findById(userId);
    }
}
