package at.htl;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

@QuarkusTest
@TestProfile(AppKeyTest.WithAppKey.class)
class AppKeyTest {

    public static class WithAppKey implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // Its own database: the restart for this profile would otherwise leave the shared one closed for the other tests
            return Map.of("drinkly.app-key", "the-app",
                    "quarkus.datasource.jdbc.url", "jdbc:h2:mem:app-key;DB_CLOSE_DELAY=-1");
        }
    }

    @Test
    void withoutTheKeyThereIsNothingHere() {
        given().get("/me").then().statusCode(404);
        given().header("X-App-Key", "wrong").get("/me").then().statusCode(404);
        given().header("X-App-Key", "wrong").contentType("application/json").body("{}")
                .post("/auth/login").then().statusCode(404);
    }

    @Test
    void withTheKeyTheAppGetsThrough() {
        given().header("X-App-Key", "the-app").get("/me").then().statusCode(401);
    }

    @Test
    void theBrowserPartOfSingleSignOnNeedsNoKey() {
        // The error page when Google isn't set up, otherwise the redirect to Google
        given().redirects().follow(false).get("/auth/sso/google/start").then().statusCode(anyOf(is(200), is(303)));
        given().redirects().follow(false).get("/auth/sso/unknown/start").then().statusCode(404);
        given().header("X-App-Key", "wrong").contentType("application/json").body("{\"code\":\"x\"}")
                .post("/auth/sso/exchange").then().statusCode(404);
    }
}
