package at.htl.account.sso;

/**
 * The person as a provider describes them. {@code email} may be null; {@code emailVerified} says whether
 * the provider confirmed it belongs to them, which is needed to link it to an existing account.
 */
public record ProviderAccount(String subject, String email, boolean emailVerified, String firstName) {
}
