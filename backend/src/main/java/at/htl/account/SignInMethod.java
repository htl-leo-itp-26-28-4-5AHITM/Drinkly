package at.htl.account;

/** How someone signed in: with email and password, through one of the single sign-on providers, or as a guest. */
public enum SignInMethod {
    EMAIL, GOOGLE, DISCORD, FACEBOOK, GUEST
}
