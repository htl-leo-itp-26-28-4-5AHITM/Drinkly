package at.htl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

import at.htl.account.sso.SsoConfig;
import jakarta.annotation.Priority;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

/**
 * With drinkly.app-key set (on the server), only the app gets through: every request needs that key in
 * X-App-Key, anything else gets a 404 as if there was nothing here. The browser part of single sign-on is
 * the exception, because the browser and the provider can't send the key.
 */
@Provider
@PreMatching
@Priority(Priorities.AUTHENTICATION - 100)
public class AppKeyFilter implements ContainerRequestFilter {

    private static final Pattern BROWSER_PATHS = Pattern.compile("/?auth/sso/[^/]+/(start|callback)/?");

    // Looked up per request: the filter is created before the configuration is ready
    @Inject
    Instance<SsoConfig> config;

    @Override
    public void filter(ContainerRequestContext request) {
        var appKey = config.get().appKey();
        if (appKey.isEmpty() || BROWSER_PATHS.matcher(request.getUriInfo().getPath()).matches()) {
            return;
        }
        String sent = request.getHeaderString("X-App-Key");
        if (sent == null || !MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8),
                appKey.get().getBytes(StandardCharsets.UTF_8))) {
            request.abortWith(Response.status(Response.Status.NOT_FOUND).build());
        }
    }
}
