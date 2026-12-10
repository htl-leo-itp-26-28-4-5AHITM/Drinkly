package at.htl.drink;

/** Fired when a user's drinks change, so their open apps reload. */
public record DrinksChanged(long userId) {
}
