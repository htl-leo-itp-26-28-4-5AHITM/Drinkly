package at.htl.drink;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.operators.multi.processors.BroadcastProcessor;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;

@ApplicationScoped
public class DrinkEvents {

    private final BroadcastProcessor<Long> processor = BroadcastProcessor.create();

    /** "connected" right away, so the app knows the stream is open, then "changed" for each change of the user's drinks. */
    public Multi<String> stream(long userId) {
        return Multi.createBy().merging().streams(
                Multi.createFrom().item("connected"),
                processor.filter(id -> id == userId).map(id -> "changed"));
    }

    // runs only after the database transaction has committed,
    // so apps never reload before the new data is visible
    void onChange(@Observes(during = TransactionPhase.AFTER_SUCCESS) DrinksChanged event) {
        processor.onNext(event.userId());
    }
}
