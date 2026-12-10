package at.htl.account.sso;

import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

import at.htl.account.SignInMethod;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Sign in with Google (OpenID Connect with PKCE). */
@ApplicationScoped
public class GoogleSso implements SsoProvider {

    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");

    @Inject
    SsoConfig config;

    @Inject
    OAuthHttp http;

    @Override
    public SignInMethod method() {
        return SignInMethod.GOOGLE;
    }

    @Override
    public boolean configured() {
        return config.sso().google().clientId().isPresent() && config.sso().google().clientSecret().isPresent();
    }

    @Override
    public URI authorizationUrl(String redirectUri, PendingSignIn pending) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", config.sso().google().clientId().orElseThrow());
        params.put("redirect_uri", redirectUri);
        params.put("response_type", "code");
        params.put("scope", "openid email profile");
        params.put("state", pending.state());
        params.put("nonce", pending.nonce());
        params.put("code_challenge", pending.codeChallenge());
        params.put("code_challenge_method", "S256");
        params.put("prompt", "select_account");
        return URI.create("https://accounts.google.com/o/oauth2/v2/auth?" + OAuthHttp.query(params));
    }

    @Override
    public ProviderAccount complete(String redirectUri, PendingSignIn pending, Map<String, String> callback)
            throws Exception {
        String clientId = config.sso().google().clientId().orElseThrow();
        JsonNode tokens = http.postForm("https://oauth2.googleapis.com/token", Map.of(
                "code", callback.getOrDefault("code", ""),
                "client_id", clientId,
                "client_secret", config.sso().google().clientSecret().orElseThrow(),
                "redirect_uri", redirectUri,
                "grant_type", "authorization_code",
                "code_verifier", pending.codeVerifier()));
        JsonNode claims = http.idTokenClaims(tokens.path("id_token").asText(null));
        if (!ISSUERS.contains(claims.path("iss").asText()) || !clientId.equals(claims.path("aud").asText())
                || !pending.nonce().equals(claims.path("nonce").asText())) {
            throw new IOException("Google's ID token is not for this app");
        }
        return new ProviderAccount(
                claims.path("sub").asText(),
                claims.path("email").asText(null),
                claims.path("email_verified").asBoolean(false),
                claims.path("given_name").asText(null));
    }
}
