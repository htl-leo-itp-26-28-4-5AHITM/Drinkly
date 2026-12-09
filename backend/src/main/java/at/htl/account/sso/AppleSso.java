package at.htl.account.sso;

import java.io.IOException;
import java.net.URI;
import java.security.PrivateKey;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

import at.htl.account.SignInMethod;
import io.smallrye.jwt.algorithm.SignatureAlgorithm;
import io.smallrye.jwt.build.Jwt;
import io.smallrye.jwt.util.KeyUtils;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Sign in with Apple. Apple posts the result back as a form ({@code response_mode=form_post}) and wants a
 * client secret that is a JWT signed with the team's key.
 */
@ApplicationScoped
public class AppleSso implements SsoProvider {

    private static final String ISSUER = "https://appleid.apple.com";

    @Inject
    SsoConfig config;

    @Inject
    OAuthHttp http;

    @Override
    public SignInMethod method() {
        return SignInMethod.APPLE;
    }

    @Override
    public boolean configured() {
        SsoConfig.Apple apple = config.sso().apple();
        return apple.clientId().isPresent() && apple.teamId().isPresent()
                && apple.keyId().isPresent() && apple.privateKey().isPresent();
    }

    @Override
    public URI authorizationUrl(String redirectUri, PendingSignIn pending) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", config.sso().apple().clientId().orElseThrow());
        params.put("redirect_uri", redirectUri);
        params.put("response_type", "code");
        params.put("response_mode", "form_post");
        params.put("scope", "name email");
        params.put("state", pending.state());
        params.put("nonce", pending.nonce());
        return URI.create(ISSUER + "/auth/authorize?" + OAuthHttp.query(params));
    }

    @Override
    public ProviderAccount complete(String redirectUri, PendingSignIn pending, Map<String, String> callback)
            throws Exception {
        String clientId = config.sso().apple().clientId().orElseThrow();
        JsonNode tokens = http.postForm(ISSUER + "/auth/token", Map.of(
                "client_id", clientId,
                "client_secret", clientSecret(clientId),
                "code", callback.getOrDefault("code", ""),
                "grant_type", "authorization_code",
                "redirect_uri", redirectUri));
        JsonNode claims = http.idTokenClaims(tokens.path("id_token").asText(null));
        if (!ISSUER.equals(claims.path("iss").asText()) || !clientId.equals(claims.path("aud").asText())
                || !pending.nonce().equals(claims.path("nonce").asText())) {
            throw new IOException("Apple's ID token is not for this app");
        }
        // Apple sends the name only the first time, and only in the callback, not in the token
        String firstName = null;
        if (callback.containsKey("user")) {
            firstName = http.parse(callback.get("user")).path("name").path("firstName").asText(null);
        }
        return new ProviderAccount(
                claims.path("sub").asText(),
                claims.path("email").asText(null),
                // a string "true" or a boolean, depending on the age of the token format
                "true".equals(claims.path("email_verified").asText()),
                firstName);
    }

    private String clientSecret(String clientId) throws Exception {
        SsoConfig.Apple apple = config.sso().apple();
        PrivateKey key = KeyUtils.decodePrivateKey(apple.privateKey().orElseThrow(), SignatureAlgorithm.ES256);
        Instant now = Instant.now();
        return Jwt.issuer(apple.teamId().orElseThrow())
                .subject(clientId)
                .audience(ISSUER)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .jws()
                .keyId(apple.keyId().orElseThrow())
                .algorithm(SignatureAlgorithm.ES256)
                .sign(key);
    }
}
