package at.htl.account.sso;

import java.util.Optional;

import io.smallrye.config.ConfigMapping;

/** Settings for single sign-on, see application.properties. A provider without a client id is turned off. */
@ConfigMapping(prefix = "drinkly")
public interface SsoConfig {

    /** The backend's address as the providers reach it, used for the callback URLs. */
    String publicUrl();

    /** Set on the server: only requests carrying it in X-App-Key get through, see {@link at.htl.AppKeyFilter}. */
    Optional<String> appKey();

    Sso sso();

    interface Sso {
        /** Where the app waits for the result of a sign-in. */
        String appRedirect();

        Client google();

        Client discord();

        Client facebook();
    }

    interface Client {
        Optional<String> clientId();

        Optional<String> clientSecret();
    }
}
