package at.htl;

import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.ext.Provider;

/** Lets clients that can't send PATCH (Android's HttpURLConnection) send a POST with X-HTTP-Method-Override. */
@Provider
@PreMatching
public class MethodOverrideFilter implements ContainerRequestFilter {

    @Override
    public void filter(ContainerRequestContext request) {
        String override = request.getHeaderString("X-HTTP-Method-Override");
        if (HttpMethod.POST.equals(request.getMethod()) && HttpMethod.PATCH.equalsIgnoreCase(override)) {
            request.setMethod(HttpMethod.PATCH);
        }
    }
}
