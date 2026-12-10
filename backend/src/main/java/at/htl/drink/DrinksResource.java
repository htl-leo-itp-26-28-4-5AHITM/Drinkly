package at.htl.drink;

import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.jboss.resteasy.reactive.RestStreamElementType;

import at.htl.Failure;
import at.htl.account.CurrentUser;
import at.htl.account.SignedIn;
import at.htl.account.User;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Multi;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** The signed-in user's drinks. */
@Path("/drinks")
@SignedIn
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class DrinksResource {

    static final int MAX_AMOUNT_ML = 5000;

    public record DrinkView(long id, int amountMl, Instant takenAt) {
        static DrinkView of(Drink drink) {
            return new DrinkView(drink.id, drink.amountMl, drink.takenAt);
        }
    }

    /** Without {@code takenAt} the drink is saved with the server's time. */
    public record NewDrink(int amountMl, Instant takenAt) {
    }

    @Inject
    CurrentUser currentUser;

    @Inject
    Event<DrinksChanged> changed;

    @Inject
    DrinkEvents events;

    @GET
    public List<DrinkView> list() {
        return Drink.<Drink>list("user.id = ?1 order by takenAt, id", currentUser.userId())
                .stream().map(DrinkView::of).toList();
    }

    @POST
    @Transactional
    public Response add(NewDrink input) {
        if (input == null || input.amountMl() <= 0 || input.amountMl() > MAX_AMOUNT_ML) {
            throw Failure.badRequest("A drink must be between 1 and " + MAX_AMOUNT_ML + " ml.");
        }
        Drink drink = new Drink();
        drink.user = User.getEntityManager().getReference(User.class, currentUser.userId());
        drink.amountMl = input.amountMl();
        // Milliseconds are plenty and every client parses them
        drink.takenAt = (input.takenAt() != null ? input.takenAt() : Instant.now()).truncatedTo(ChronoUnit.MILLIS);
        drink.persist();

        changed.fire(new DrinksChanged(currentUser.userId()));
        return Response.created(URI.create("/drinks/" + drink.id)).entity(DrinkView.of(drink)).build();
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public Response delete(@PathParam("id") long id) {
        if (Drink.delete("id = ?1 and user.id = ?2", id, currentUser.userId()) == 0) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        changed.fire(new DrinksChanged(currentUser.userId()));
        return Response.noContent().build();
    }

    /** Server-sent events: "connected" when the stream opens, "changed" whenever a drink is added or removed. */
    @GET
    @Path("/events")
    @Blocking // the sign-in check reads the database
    @Produces(MediaType.SERVER_SENT_EVENTS)
    @RestStreamElementType(MediaType.TEXT_PLAIN)
    public Multi<String> events() {
        return events.stream(currentUser.userId());
    }
}
