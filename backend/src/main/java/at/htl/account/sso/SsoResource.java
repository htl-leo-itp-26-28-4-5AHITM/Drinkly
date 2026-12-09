package at.htl.account.sso;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jboss.logging.Logger;

import at.htl.Failure;
import at.htl.account.AccountDtos.AuthResponse;
import at.htl.account.SignInMethod;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * Single sign-on in the browser. The app opens {@code /auth/sso/<provider>/start}; after signing in at the
 * provider, the callback sends the browser to {@code drinkly://auth?code=...}, and the app trades that
 * one-time code for a session at {@code /auth/sso/exchange}. The session token itself never appears in a URL.
 */
@Path("/auth/sso")
@Singleton
public class SsoResource {

    private static final Logger LOG = Logger.getLogger(SsoResource.class);
    private static final Duration PENDING_LIFETIME = Duration.ofMinutes(10);
    private static final Duration CODE_LIFETIME = Duration.ofMinutes(2);

    public record Exchange(String code) {
    }

    private record IssuedCode(AuthResponse response, Instant expiresAt) {
    }

    // Short-lived, so they are kept in memory: a restart only cancels sign-ins that are under way
    private final Map<String, PendingSignIn> pending = new ConcurrentHashMap<>();
    private final Map<String, IssuedCode> codes = new ConcurrentHashMap<>();

    @Inject
    SsoConfig config;

    @Inject
    Instance<SsoProvider> providers;

    @Inject
    SsoAccounts accounts;

    @GET
    @Path("/{provider}/start")
    public Response start(@PathParam("provider") String name) {
        SsoProvider provider = provider(name);
        if (provider == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        if (!provider.configured()) {
            return backToApp(Map.of("error", label(provider) + " sign-in isn't set up on this server yet."));
        }
        forgetExpired();
        PendingSignIn signIn = PendingSignIn.start(provider.method(), Instant.now().plus(PENDING_LIFETIME));
        pending.put(signIn.state(), signIn);
        return Response.seeOther(provider.authorizationUrl(callbackUrl(provider), signIn)).build();
    }

    @GET
    @Path("/{provider}/callback")
    public Response callback(@PathParam("provider") String name, @Context UriInfo uri) {
        return complete(name, single(uri.getQueryParameters()));
    }

    /** Apple posts its answer as a form. */
    @POST
    @Path("/{provider}/callback")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response formCallback(@PathParam("provider") String name, MultivaluedMap<String, String> form) {
        return complete(name, single(form));
    }

    @POST
    @Path("/exchange")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public AuthResponse exchange(Exchange exchange) {
        IssuedCode issued = exchange == null || exchange.code() == null ? null : codes.remove(exchange.code());
        if (issued == null || issued.expiresAt().isBefore(Instant.now())) {
            throw Failure.badRequest("This sign-in has expired. Please try again.");
        }
        return issued.response();
    }

    private Response complete(String name, Map<String, String> callback) {
        SsoProvider provider = provider(name);
        if (provider == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        PendingSignIn signIn = pending.remove(callback.getOrDefault("state", ""));
        if (callback.containsKey("error")) {
            // e.g. the person tapped "Cancel" at the provider
            return backToApp(Map.of("error", "cancelled"));
        }
        if (signIn == null || signIn.method() != provider.method() || signIn.expiresAt().isBefore(Instant.now())) {
            return backToApp(Map.of("error", "This sign-in has expired. Please try again."));
        }
        try {
            ProviderAccount account = provider.complete(callbackUrl(provider), signIn, callback);
            AuthResponse response = accounts.signIn(provider.method(), account);
            String code = PendingSignIn.random();
            codes.put(code, new IssuedCode(response, Instant.now().plus(CODE_LIFETIME)));
            return backToApp(Map.of("code", code));
        } catch (Exception e) {
            LOG.warnf(e, "%s sign-in failed", label(provider));
            return backToApp(Map.of("error", "Signing in with " + label(provider) + " didn't work. Please try again."));
        }
    }

    /**
     * A page that opens the app. In-app browser sessions catch the navigation themselves; the button is for
     * browsers that don't follow a redirect into an app without a tap.
     */
    private Response backToApp(Map<String, String> params) {
        String target = config.sso().appRedirect() + "?" + OAuthHttp.query(params);
        String escaped = target.replace("&", "&amp;").replace("\"", "&quot;");
        String html = """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Drinkly</title>
                <style>
                body { font-family: system-ui, sans-serif; background: #EFF6FC; color: #1B2B3F;
                       display: grid; place-items: center; min-height: 100vh; margin: 0; }
                a { background: #1F7AC6; color: #fff; padding: 14px 28px; border-radius: 999px;
                    text-decoration: none; font-weight: 600; }
                </style>
                </head>
                <body>
                <a href="%s">Back to Drinkly</a>
                <script>location.replace(%s)</script>
                </body>
                </html>
                """.formatted(escaped, jsString(target));
        return Response.ok(html, MediaType.TEXT_HTML_TYPE.withCharset("utf-8"))
                .header("Cache-Control", "no-store")
                .build();
    }

    private SsoProvider provider(String name) {
        for (SsoProvider provider : providers) {
            if (provider.method().name().equalsIgnoreCase(name)) {
                return provider;
            }
        }
        return null;
    }

    private String callbackUrl(SsoProvider provider) {
        String base = config.publicUrl().replaceAll("/+$", "");
        return base + "/auth/sso/" + provider.method().name().toLowerCase(Locale.ROOT) + "/callback";
    }

    private void forgetExpired() {
        Instant now = Instant.now();
        pending.values().removeIf(p -> p.expiresAt().isBefore(now));
        codes.values().removeIf(c -> c.expiresAt().isBefore(now));
    }

    private static String label(SsoProvider provider) {
        String name = provider.method().name();
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    private static Map<String, String> single(MultivaluedMap<String, String> params) {
        Map<String, String> result = new HashMap<>();
        params.forEach((key, values) -> {
            if (!values.isEmpty()) {
                result.put(key, values.getFirst());
            }
        });
        return result;
    }

    private static String jsString(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c") + "\"";
    }
}
