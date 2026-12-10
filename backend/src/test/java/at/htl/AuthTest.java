package at.htl;

import static at.htl.Api.as;
import static at.htl.Api.json;
import static at.htl.Api.register;
import static at.htl.Api.uniqueEmail;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import at.htl.account.User;
import io.quarkus.narayana.jta.QuarkusTransaction;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class AuthTest {

    @Test
    void registerReturnsATokenAndAnAccountWithoutName() {
        String email = uniqueEmail();
        json().body(Map.of("email", email.toUpperCase(), "password", "correct horse"))
                .post("/auth/register")
                .then().statusCode(201)
                .body("token", notNullValue())
                .body("user.email", equalTo(email))
                .body("user.name", nullValue())
                .body("user.signInMethod", equalTo("EMAIL"))
                .body("user.hasPassword", equalTo(true));
    }

    @Test
    void registerRejectsBadInput() {
        json().body(Map.of("email", "not-an-email", "password", "correct horse"))
                .post("/auth/register").then().statusCode(400);
        json().body(Map.of("email", uniqueEmail(), "password", "short"))
                .post("/auth/register").then().statusCode(400);
    }

    @Test
    void registerRejectsAnEmailThatIsTaken() {
        String email = uniqueEmail();
        register(email, "correct horse");
        json().body(Map.of("email", email, "password", "another password"))
                .post("/auth/register").then().statusCode(409);
    }

    @Test
    void loginChecksThePassword() {
        String email = uniqueEmail();
        register(email, "correct horse");
        json().body(Map.of("email", email, "password", "correct horse"))
                .post("/auth/login").then().statusCode(200).body("token", notNullValue());
        json().body(Map.of("email", email, "password", "wrong horse"))
                .post("/auth/login").then().statusCode(401);
        json().body(Map.of("email", uniqueEmail(), "password", "correct horse"))
                .post("/auth/login").then().statusCode(401);
    }

    @Test
    void endpointsNeedAValidToken() {
        json().get("/me").then().statusCode(401);
        as("made-up").get("/me").then().statusCode(401);
        json().get("/drinks").then().statusCode(401);
    }

    @Test
    void logoutEndsTheSession() {
        String token = register();
        as(token).get("/me").then().statusCode(200);
        as(token).post("/auth/logout").then().statusCode(204);
        as(token).get("/me").then().statusCode(401);
    }

    @Test
    void nameAndEmailCanBeChanged() {
        String token = register();
        String email = uniqueEmail();
        as(token).body(Map.of("name", "  Alice ", "email", email))
                .patch("/me")
                .then().statusCode(200)
                .body("name", equalTo("Alice"))
                .body("email", equalTo(email));
        as(token).get("/me").then().body("name", equalTo("Alice"));
        as(token).body(Map.of("name", " ")).patch("/me").then().statusCode(400);
    }

    @Test
    void patchCanBeSentAsPostWithAnOverride() {
        String token = register();
        as(token).header("X-HTTP-Method-Override", "PATCH").body(Map.of("name", "Bea"))
                .post("/me")
                .then().statusCode(200)
                .body("name", equalTo("Bea"));
    }

    @Test
    void emailCannotBeChangedToOneThatIsTaken() {
        String taken = uniqueEmail();
        register(taken, "correct horse");
        String token = register();
        as(token).body(Map.of("email", taken)).patch("/me").then().statusCode(409);
    }

    @Test
    void passwordChangeNeedsTheCurrentPasswordAndSignsOutOtherDevices() {
        String email = uniqueEmail();
        String token = register(email, "correct horse");
        String otherDevice = json().body(Map.of("email", email, "password", "correct horse"))
                .post("/auth/login").then().extract().path("token");

        as(token).body(Map.of("currentPassword", "wrong horse", "newPassword", "battery staple"))
                .put("/me/password").then().statusCode(403);
        as(token).body(Map.of("currentPassword", "correct horse", "newPassword", "battery staple"))
                .put("/me/password").then().statusCode(204);

        as(token).get("/me").then().statusCode(200);
        as(otherDevice).get("/me").then().statusCode(401);
        json().body(Map.of("email", email, "password", "battery staple"))
                .post("/auth/login").then().statusCode(200);
    }

    @Test
    void deletingTheAccountRemovesItsDataAndSignsOutEverywhere() {
        String email = uniqueEmail();
        String token = register(email, "correct horse");
        String otherDevice = json().body(Map.of("email", email, "password", "correct horse"))
                .post("/auth/login").then().extract().path("token");
        as(token).body(Map.of("amountMl", 250)).post("/drinks").then().statusCode(201);
        as(token).body(Map.of("name", "Kitchen")).put("/bottles/Drinkly Bottle 1A2B").then().statusCode(200);

        as(token).delete("/me").then().statusCode(204);

        as(token).get("/me").then().statusCode(401);
        as(otherDevice).get("/me").then().statusCode(401);
        json().body(Map.of("email", email, "password", "correct horse"))
                .post("/auth/login").then().statusCode(401);
        // The email is free again
        json().body(Map.of("email", email, "password", "correct horse"))
                .post("/auth/register").then().statusCode(201);
    }

    @Test
    void deletingNeedsASignIn() {
        json().delete("/me").then().statusCode(401);
    }

    @Test
    void aGuestHasNoLoginAndCanOnlyChangeTheName() {
        Map<String, Object> response = json().post("/auth/guest").then().statusCode(201)
                .body("user.signInMethod", equalTo("GUEST"))
                .body("user.email", nullValue())
                .body("user.name", nullValue())
                .body("user.hasPassword", equalTo(false))
                .extract().path("$");
        String token = (String) response.get("token");
        long id = ((Number) as(token).get("/me").then().statusCode(200).extract().path("id")).longValue();
        assertTrue(QuarkusTransaction.requiringNew().call(() -> User.<User>findById(id).guest));

        as(token).body(Map.of("name", "Gast")).patch("/me").then().statusCode(200).body("name", equalTo("Gast"));
        as(token).body(Map.of("name", "Gregor")).patch("/me").then().statusCode(200).body("name", equalTo("Gregor"));
        as(token).body(Map.of("email", uniqueEmail())).patch("/me").then().statusCode(403);
        as(token).body(Map.of("currentPassword", "x", "newPassword", "battery staple"))
                .put("/me/password").then().statusCode(400);
        as(token).body(Map.of("amountMl", 250)).post("/drinks").then().statusCode(201);
        as(token).delete("/me").then().statusCode(204);
    }

    @Test
    void accountsWithEmailAreNoGuests() {
        String token = register();
        long id = ((Number) as(token).get("/me").then().extract().path("id")).longValue();
        assertFalse(QuarkusTransaction.requiringNew().call(() -> User.<User>findById(id).guest));
    }
}
