package at.htl.account;

import java.time.Instant;
import java.util.Optional;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    /** Lower-case; null when a sign-on provider didn't share a verified email. */
    @Column(unique = true, length = 254)
    public String email;

    /** Null for accounts that only sign in with Google, Discord or Facebook. */
    @Column(name = "password_hash")
    public String passwordHash;

    /** Null until set during onboarding ("How should we call you?"). */
    @Column(name = "display_name", length = 40)
    public String displayName;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    /** Uses the app without an account: no email or password, so nobody can sign in to it again. */
    @Column(name = "is_guest", nullable = false)
    public boolean guest;

    public static Optional<User> findByEmail(String email) {
        return find("email", email).firstResultOptional();
    }
}
