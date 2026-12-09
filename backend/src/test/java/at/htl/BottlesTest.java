package at.htl;

import static at.htl.Api.as;
import static at.htl.Api.json;
import static at.htl.Api.register;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class BottlesTest {

    @Test
    void bottleNamesAreSavedPerUser() {
        String alice = register();
        String bob = register();

        as(alice).body(Map.of("name", " Kitchen ")).put("/bottles/Drinkly Bottle 4F2A")
                .then().statusCode(200)
                .body("key", equalTo("Drinkly Bottle 4F2A"))
                .body("name", equalTo("Kitchen"));

        as(alice).get("/bottles").then().statusCode(200).body("name", contains("Kitchen"));
        as(bob).get("/bottles").then().statusCode(200).body("$", empty());
    }

    @Test
    void renamingAgainReplacesTheName() {
        String token = register();
        as(token).body(Map.of("name", "Kitchen")).put("/bottles/Drinkly Bottle 1A2B").then().statusCode(200);
        as(token).body(Map.of("name", "Office")).put("/bottles/Drinkly Bottle 1A2B").then().statusCode(200);
        as(token).get("/bottles").then().body("name", contains("Office"));
    }

    @Test
    void forgettingGoesBackToTheBottlesOwnName() {
        String token = register();
        as(token).body(Map.of("name", "Kitchen")).put("/bottles/Drinkly Bottle 1A2B").then().statusCode(200);
        as(token).delete("/bottles/Drinkly Bottle 1A2B").then().statusCode(204);
        as(token).get("/bottles").then().body("$", empty());
        // Forgetting a bottle without a name is fine too
        as(token).delete("/bottles/Drinkly Bottle 9999").then().statusCode(204);
    }

    @Test
    void namesMustBeSensible() {
        String token = register();
        as(token).body(Map.of("name", "  ")).put("/bottles/Drinkly Bottle 1A2B").then().statusCode(400);
        as(token).body(Map.of("name", "x".repeat(31))).put("/bottles/Drinkly Bottle 1A2B").then().statusCode(400);
    }

    @Test
    void namesNeedASignIn() {
        json().get("/bottles").then().statusCode(401);
    }
}
