package at.htl.account.sso;

import java.time.Instant;
import java.util.Locale;

import at.htl.account.AccountDtos.AuthResponse;
import at.htl.account.AccountDtos.UserView;
import at.htl.account.Accounts;
import at.htl.account.SignInMethod;
import at.htl.account.Sessions;
import at.htl.account.User;
import at.htl.account.UserIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

/** Finds or creates the user for an account at a provider and signs them in. */
@ApplicationScoped
public class SsoAccounts {

    @Inject
    Sessions sessions;

    /**
     * Known provider accounts sign in to their user. Otherwise a verified email that already has an
     * account links to it; anything else becomes a new user, named during onboarding.
     */
    @Transactional
    public AuthResponse signIn(SignInMethod provider, ProviderAccount account) {
        String email = account.email() == null ? null : account.email().trim().toLowerCase(Locale.ROOT);
        boolean verified = email != null && account.emailVerified();

        User user = UserIdentity.find(provider, account.subject()).map(identity -> identity.user)
                .or(() -> verified ? User.findByEmail(email) : java.util.Optional.empty())
                .orElse(null);
        if (user == null) {
            boolean emailFree = verified && User.findByEmail(email).isEmpty();
            user = Accounts.newUser(emailFree ? email : null, null);
            user.persist();
        }
        if (UserIdentity.find(provider, account.subject()).isEmpty()) {
            UserIdentity identity = new UserIdentity();
            identity.user = user;
            identity.provider = provider;
            identity.subject = account.subject();
            identity.createdAt = Instant.now();
            identity.persist();
        }

        String token = sessions.start(user, provider);
        String suggestedName = user.displayName == null ? account.firstName() : null;
        return new AuthResponse(token, UserView.of(user, provider), suggestedName);
    }
}
