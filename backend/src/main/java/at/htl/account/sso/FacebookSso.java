package at.htl.account.sso;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

import at.htl.account.SignInMethod;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Facebook Login: trades the code for an access token and asks the Graph API who it belongs to. */
@ApplicationScoped
public class FacebookSso implements SsoProvider {

    private static final String GRAPH = "https://graph.facebook.com/v21.0";

    @Inject
    SsoConfig config;

    @Inject
    OAuthHttp http;

    @Override
    public SignInMethod method() {
        return SignInMethod.FACEBOOK;
    }

    @Override
    public boolean configured() {
        return config.sso().facebook().clientId().isPresent() && config.sso().facebook().clientSecret().isPresent();
    }

    @Override
    public URI authorizationUrl(String redirectUri, PendingSignIn pending) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", config.sso().facebook().clientId().orElseThrow());
        params.put("redirect_uri", redirectUri);
        params.put("response_type", "code");
        params.put("scope", "public_profile,email");
        params.put("state", pending.state());
        return URI.create("https://www.facebook.com/v21.0/dialog/oauth?" + OAuthHttp.query(params));
    }

    @Override
    public ProviderAccount complete(String redirectUri, PendingSignIn pending, Map<String, String> callback)
            throws Exception {
        JsonNode token = http.get(GRAPH + "/oauth/access_token", Map.of(
                "client_id", config.sso().facebook().clientId().orElseThrow(),
                "client_secret", config.sso().facebook().clientSecret().orElseThrow(),
                "redirect_uri", redirectUri,
                "code", callback.getOrDefault("code", "")));
        JsonNode me = http.get(GRAPH + "/me", Map.of(
                "fields", "id,first_name,email",
                "access_token", token.path("access_token").asText()));
        // Facebook doesn't say whether the email was confirmed, so it is never used to link accounts
        return new ProviderAccount(me.path("id").asText(), me.path("email").asText(null), false,
                me.path("first_name").asText(null));
    }
}
