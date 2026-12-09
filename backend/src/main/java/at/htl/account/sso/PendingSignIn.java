package at.htl.account.sso;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

import at.htl.account.SignInMethod;

/** A sign-in that was started in the browser and hasn't come back from the provider yet. */
public record PendingSignIn(SignInMethod method, String state, String codeVerifier, String nonce, Instant expiresAt) {

    private static final SecureRandom RANDOM = new SecureRandom();

    static PendingSignIn start(SignInMethod method, Instant expiresAt) {
        return new PendingSignIn(method, random(), random(), random(), expiresAt);
    }

    /** PKCE: the hash of the verifier goes to the authorization page, the verifier itself to the token request. */
    public String codeChallenge() {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes());
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
