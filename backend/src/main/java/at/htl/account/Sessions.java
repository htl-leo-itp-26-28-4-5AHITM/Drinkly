package at.htl.account;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/**
 * Login sessions. The app gets a random token and sends it as {@code Authorization: Bearer <token>};
 * the database only keeps its SHA-256 hash, so a leaked database doesn't leak working tokens.
 */
@ApplicationScoped
public class Sessions {

    static final Duration LIFETIME = Duration.ofDays(180);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Starts a session for {@code user} and returns its token. */
    @Transactional
    public String start(User user, SignInMethod method) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Session session = new Session();
        session.user = user;
        session.tokenHash = hash(token);
        session.signInMethod = method;
        session.createdAt = Instant.now();
        session.expiresAt = session.createdAt.plus(LIFETIME);
        session.persist();
        return token;
    }

    public Optional<Session> find(String token) {
        return Session.<Session>find("tokenHash = ?1 and expiresAt > ?2", hash(token), Instant.now())
                .firstResultOptional();
    }

    @Transactional
    public void end(long sessionId) {
        Session.deleteById(sessionId);
    }

    /** Signs out every other device of the user, e.g. after a password change. */
    @Transactional
    public void endAllExcept(long userId, long keepSessionId) {
        Session.delete("user.id = ?1 and id <> ?2", userId, keepSessionId);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
