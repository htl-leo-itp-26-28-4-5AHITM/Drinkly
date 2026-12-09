package at.htl.account.sso;

import java.net.URI;
import java.util.Map;

import at.htl.account.SignInMethod;

/** One single sign-on provider, using the OAuth 2.0 authorization code flow. */
public interface SsoProvider {

    SignInMethod method();

    boolean configured();

    /** The provider's sign-in page; it sends the person back to {@code redirectUri}. */
    URI authorizationUrl(String redirectUri, PendingSignIn pending);

    /** Trades the parameters of the callback for the person's account details. */
    ProviderAccount complete(String redirectUri, PendingSignIn pending, Map<String, String> callback) throws Exception;
}
