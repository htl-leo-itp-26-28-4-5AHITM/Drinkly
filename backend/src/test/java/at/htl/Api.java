package at.htl;

import static io.restassured.RestAssured.given;

import java.util.Map;
import java.util.UUID;

import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

/** Helpers for the API tests. */
final class Api {

    private Api() {
    }

    static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    /** Registers a new account and returns its token. */
    static String register(String email, String password) {
        return json().body(Map.of("email", email, "password", password))
                .post("/auth/register")
                .then().statusCode(201)
                .extract().path("token");
    }

    static String register() {
        return register(uniqueEmail(), "correct horse");
    }

    static RequestSpecification json() {
        return given().contentType(ContentType.JSON);
    }

    static RequestSpecification as(String token) {
        return json().header("Authorization", "Bearer " + token);
    }
}
