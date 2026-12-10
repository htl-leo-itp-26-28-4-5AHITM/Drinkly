package at.htl;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/** Without client ids, whatever a local .env sets up. */
@QuarkusTest
@TestProfile(UnconfiguredSsoTest.WithoutProviders.class)
class UnconfiguredSsoTest {

    public static class WithoutProviders implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // Its own database: the restart for this profile would otherwise leave the shared one closed for the other tests
            return Map.of("drinkly.sso.google.client-id", "",
                    "drinkly.sso.discord.client-id", "",
                    "drinkly.sso.facebook.client-id", "",
                    "quarkus.datasource.jdbc.url", "jdbc:h2:mem:unconfigured-sso;DB_CLOSE_DELAY=-1");
        }
    }

    @Test
    void anUnconfiguredProviderSendsAnErrorBackToTheApp() {
        for (String provider : new String[] { "google", "discord", "facebook" }) {
            given().redirects().follow(false)
                    .get("/auth/sso/" + provider + "/start")
                    .then().statusCode(200)
                    .body(containsString("drinkly://auth?error="));
        }
    }
}
