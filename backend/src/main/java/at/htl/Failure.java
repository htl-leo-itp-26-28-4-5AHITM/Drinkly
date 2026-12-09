package at.htl;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Errors with a message the apps can show as is. */
public final class Failure {

    private Failure() {
    }

    public static WebApplicationException of(Response.Status status, String message) {
        return new WebApplicationException(Response.status(status)
                .type(MediaType.TEXT_PLAIN)
                .entity(message)
                .build());
    }

    public static WebApplicationException badRequest(String message) {
        return of(Response.Status.BAD_REQUEST, message);
    }
}
