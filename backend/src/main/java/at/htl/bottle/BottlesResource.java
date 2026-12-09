package at.htl.bottle;

import java.time.Instant;
import java.util.List;

import at.htl.Failure;
import at.htl.account.CurrentUser;
import at.htl.account.SignedIn;
import at.htl.account.User;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** The names the signed-in user gave their bottles, by what each bottle advertises. */
@Path("/bottles")
@SignedIn
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class BottlesResource {

    static final int MAX_NAME_LENGTH = 30;

    public record BottleView(String key, String name) {
        static BottleView of(BottleName bottle) {
            return new BottleView(bottle.bottleKey, bottle.name);
        }
    }

    public record Rename(String name) {
    }

    @Inject
    CurrentUser currentUser;

    @GET
    public List<BottleView> list() {
        return BottleName.<BottleName>list("user.id = ?1 order by bottleKey", currentUser.userId())
                .stream().map(BottleView::of).toList();
    }

    @PUT
    @Path("/{key}")
    @Transactional
    public BottleView rename(@PathParam("key") String key, Rename rename) {
        String name = rename == null || rename.name() == null ? "" : rename.name().trim();
        if (name.isEmpty()) {
            throw Failure.badRequest("Please enter a name.");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw Failure.badRequest("Please use at most " + MAX_NAME_LENGTH + " characters.");
        }
        if (key.isBlank() || key.length() > 255) {
            throw Failure.badRequest("Unknown bottle.");
        }
        BottleName bottle = find(key);
        if (bottle == null) {
            bottle = new BottleName();
            bottle.user = User.getEntityManager().getReference(User.class, currentUser.userId());
            bottle.bottleKey = key;
        }
        bottle.name = name;
        bottle.updatedAt = Instant.now();
        bottle.persist();
        return BottleView.of(bottle);
    }

    /** Goes back to the bottle's own name; fine to call when there is no name. */
    @DELETE
    @Path("/{key}")
    @Transactional
    public Response forget(@PathParam("key") String key) {
        BottleName.delete("user.id = ?1 and bottleKey = ?2", currentUser.userId(), key);
        return Response.noContent().build();
    }

    private BottleName find(String key) {
        return BottleName.<BottleName>find("user.id = ?1 and bottleKey = ?2", currentUser.userId(), key)
                .firstResult();
    }
}
