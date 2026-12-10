package at.htl.account.sso;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

import at.htl.account.SignInMethod;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Sign in with Discord: trades the code for an access token and asks the API whose it is. */
@ApplicationScoped
public class DiscordSso implements SsoProvider {

    private static final String API = "https://discord.com/api/v10";

    @Inject
    SsoConfig config;

    @Inject
    OAuthHttp http;

    @Override
    public SignInMethod method() {
        return SignInMethod.DISCORD;
    }

    @Override
    public boolean configured() {
        return config.sso().discord().clientId().isPresent() && config.sso().discord().clientSecret().isPresent();
    }

    @Override
    public URI authorizationUrl(String redirectUri, PendingSignIn pending) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", config.sso().discord().clientId().orElseThrow());
        params.put("redirect_uri", redirectUri);
        params.put("response_type", "code");
        params.put("scope", "identify email");
        params.put("state", pending.state());
        params.put("code_challenge", pending.codeChallenge());
        params.put("code_challenge_method", "S256");
        return URI.create("https://discord.com/oauth2/authorize?" + OAuthHttp.query(params));
    }

    @Override
    public ProviderAccount complete(String redirectUri, PendingSignIn pending, Map<String, String> callback)
            throws Exception {
        JsonNode token = http.postForm(API + "/oauth2/token", Map.of(
                "client_id", config.sso().discord().clientId().orElseThrow(),
                "client_secret", config.sso().discord().clientSecret().orElseThrow(),
                "grant_type", "authorization_code",
                "code", callback.getOrDefault("code", ""),
                "redirect_uri", redirectUri,
                "code_verifier", pending.codeVerifier()));
        JsonNode me = http.getAuthorized(API + "/users/@me", token.path("access_token").asText());
        // global_name is the display name; accounts that never set one only have their username
        String name = me.path("global_name").asText(null);
        return new ProviderAccount(
                me.path("id").asText(),
                me.path("email").asText(null),
                me.path("verified").asBoolean(false),
                name != null ? name : me.path("username").asText(null));
    }
}
