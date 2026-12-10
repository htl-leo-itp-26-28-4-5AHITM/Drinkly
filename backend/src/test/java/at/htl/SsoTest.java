package at.htl;

import static at.htl.Api.as;
import static at.htl.Api.json;
import static at.htl.Api.register;
import static at.htl.Api.uniqueEmail;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import at.htl.account.AccountDtos.AuthResponse;
import at.htl.account.SignInMethod;
import at.htl.account.sso.ProviderAccount;
import at.htl.account.sso.SsoAccounts;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
class SsoTest {

    @Inject
    SsoAccounts accounts;

    private static String subject() {
        return UUID.randomUUID().toString();
    }

    @Test
    void aNewProviderAccountBecomesAUserWithoutName() {
        String email = uniqueEmail();
        AuthResponse response = accounts.signIn(SignInMethod.GOOGLE, new ProviderAccount(subject(), email, true, "Alice"));

        assertEquals(email, response.user().email());
        assertNull(response.user().name());
        assertEquals("Alice", response.suggestedName());
        assertEquals(SignInMethod.GOOGLE, response.user().signInMethod());
        as(response.token()).get("/me").then().statusCode(200).body("hasPassword", equalTo(false));
    }

    @Test
    void theSameProviderAccountSignsInToTheSameUser() {
        String subject = subject();
        long first = accounts.signIn(SignInMethod.DISCORD, new ProviderAccount(subject, null, false, null)).user().id();
        long second = accounts.signIn(SignInMethod.DISCORD, new ProviderAccount(subject, null, false, null)).user().id();
        assertEquals(first, second);
    }

    @Test
    void aVerifiedEmailLinksToTheExistingAccount() {
        String email = uniqueEmail();
        String token = register(email, "correct horse");
        long id = ((Number) as(token).get("/me").then().extract().path("id")).longValue();

        AuthResponse response = accounts.signIn(SignInMethod.GOOGLE, new ProviderAccount(subject(), email, true, "Al"));
        assertEquals(id, response.user().id());
        assertTrue(response.user().hasPassword());
    }

    @Test
    void anUnverifiedEmailDoesNotLink() {
        String email = uniqueEmail();
        String token = register(email, "correct horse");
        long id = ((Number) as(token).get("/me").then().extract().path("id")).longValue();

        AuthResponse response = accounts.signIn(SignInMethod.FACEBOOK, new ProviderAccount(subject(), email, false, null));
        assertNotEquals(id, response.user().id());
        assertNull(response.user().email());
    }

    @Test
    void afterProviderSignInTheNameCanOnlyBeSetOnce() {
        String token = accounts.signIn(SignInMethod.GOOGLE, new ProviderAccount(subject(), uniqueEmail(), true, null)).token();

        as(token).body(Map.of("name", "Alice")).patch("/me").then().statusCode(200).body("name", equalTo("Alice"));
        as(token).body(Map.of("name", "Bob")).patch("/me").then().statusCode(403);
        as(token).body(Map.of("email", uniqueEmail())).patch("/me").then().statusCode(403);
        as(token).body(Map.of("currentPassword", "x", "newPassword", "battery staple"))
                .put("/me/password").then().statusCode(400);
    }

    @Test
    void anUnconfiguredProviderSendsAnErrorBackToTheApp() {
        given().redirects().follow(false)
                .get("/auth/sso/google/start")
                .then().statusCode(200)
                .body(containsString("drinkly://auth?error="));
        given().get("/auth/sso/myspace/start").then().statusCode(404);
    }

    @Test
    void unknownCodesCannotBeExchanged() {
        json().body(Map.of("code", "made-up")).post("/auth/sso/exchange").then().statusCode(400);
    }
}
