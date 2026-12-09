package at.htl.account.sso;

import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithName;

/** Settings for single sign-on, see application.properties. A provider without a client id is turned off. */
@ConfigMapping(prefix = "drinkly")
public interface SsoConfig {

    /** The backend's address as the providers reach it, used for the callback URLs. */
    String publicUrl();

    Sso sso();

    interface Sso {
        /** Where the app waits for the result of a sign-in. */
        String appRedirect();

        Client google();

        Apple apple();

        Client facebook();
    }

    interface Client {
        Optional<String> clientId();

        Optional<String> clientSecret();
    }

    interface Apple {
        /** The Services ID. */
        Optional<String> clientId();

        Optional<String> teamId();

        Optional<String> keyId();

        /** The .p8 key in PEM form. */
        @WithName("private-key")
        Optional<String> privateKey();
    }
}
