package at.htl.bottle;

import java.time.Instant;

import at.htl.account.User;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** The name a user gave one of their bottles in the app. */
@Entity
@Table(name = "bottle_names")
public class BottleName extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public User user;

    /** What the bottle advertises, e.g. "Drinkly Bottle 4F2A". */
    @Column(name = "bottle_key", nullable = false)
    public String bottleKey;

    @Column(nullable = false, length = 30)
    public String name;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;
}
