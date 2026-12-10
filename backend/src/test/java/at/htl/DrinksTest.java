package at.htl;

import static at.htl.Api.as;
import static at.htl.Api.register;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class DrinksTest {

    @Test
    void drinksAreSavedPerUser() {
        String alice = register();
        String bob = register();

        as(alice).body(Map.of("amountMl", 250, "takenAt", "2026-12-01T08:00:00Z"))
                .post("/drinks")
                .then().statusCode(201)
                .body("id", notNullValue())
                .body("amountMl", equalTo(250))
                .body("takenAt", equalTo("2026-12-01T08:00:00Z"));
        as(alice).body(Map.of("amountMl", 500)).post("/drinks").then().statusCode(201);

        as(alice).get("/drinks").then().statusCode(200)
                .body("amountMl", contains(250, 500));
        as(bob).get("/drinks").then().statusCode(200).body("$", empty());
    }

    @Test
    void amountMustBeSensible() {
        String token = register();
        as(token).body(Map.of("amountMl", 0)).post("/drinks").then().statusCode(400);
        as(token).body(Map.of("amountMl", 6000)).post("/drinks").then().statusCode(400);
    }

    @Test
    void onlyOwnDrinksCanBeDeleted() {
        String alice = register();
        String bob = register();
        int id = as(alice).body(Map.of("amountMl", 250)).post("/drinks").then().extract().path("id");

        as(bob).delete("/drinks/" + id).then().statusCode(404);
        as(alice).get("/drinks").then().body("$", hasSize(1));
        as(alice).delete("/drinks/" + id).then().statusCode(204);
        as(alice).get("/drinks").then().body("$", empty());
    }
}
