# backend

The Drinkly backend: accounts and each account's drinks.

## API

Everything but signing in needs `Authorization: Bearer <token>`. Errors come back as plain text
that the apps show as is.

| Endpoint | |
| --- | --- |
| `POST /auth/register` `{email, password}` | New account, answers `{token, user, suggestedName}` |
| `POST /auth/login` `{email, password}` | Same answer |
| `POST /auth/logout` | Ends this session |
| `GET /auth/sso/{google,discord,facebook}/start` | Opened in a browser, see below |
| `POST /auth/sso/exchange` `{code}` | Trades the code from `drinkly://auth?code=...` for `{token, user, suggestedName}` |
| `GET /me`, `PATCH /me` `{name?, email?}` | The account. Name and email only after signing in with email; a provider account may set its name once |
| `PUT /me/password` `{currentPassword, newPassword}` | Signs out the other devices |
| `GET /drinks`, `POST /drinks` `{amountMl, takenAt?}`, `DELETE /drinks/{id}` | The account's drinks |
| `GET /drinks/events` | Server-sent events: `connected`, then `changed` for each change |
| `GET /bottles` | The names the user gave their bottles: `[{key, name}]` |
| `PUT /bottles/{key}` `{name}`, `DELETE /bottles/{key}` | Names a bottle or goes back to its own name; `key` is what the bottle advertises, e.g. `Drinkly Bottle 4F2A` |

`user` is `{id, email, name, signInMethod, hasPassword}`; `name` is `null` until onboarding sets it.

## Database

Flyway owns the schema (`src/main/resources/db/migration`): `users`, `user_identities` (accounts at
Google, Discord or Facebook), `sessions` (only a hash of each token is stored), `drinks` and `bottle_names` (names users gave their bottles). Passwords are
stored as PBKDF2-SHA256 hashes. Version 1 replaces the old `DrinkingRecord` table, whose entries had
no accounts.

## Sign in with Google, Discord or Facebook

The app opens `/auth/sso/<provider>/start` in a browser. The backend sends the person to the provider,
takes the answer at `<drinkly.public-url>/auth/sso/<provider>/callback`, finds or creates the user and
sends the browser to `drinkly://auth?code=...`. A provider is off (the app shows "isn't set up") until
its settings in `application.properties` are filled in, e.g. through environment variables like
`DRINKLY_SSO_GOOGLE_CLIENT_ID`. Register the callback URL at each provider:

- **Google:** OAuth client of type "Web application". `http://localhost:8080` works for testing.
- **Discord:** an application at discord.com/developers/applications, with the callback URL added as a
  redirect under OAuth2. `http://localhost:8080` works for testing.
- **Facebook:** an app with Facebook Login. Needs https, except for `localhost`.

A provider account signs in to the user it was linked to before. Otherwise a verified email links it to
the account with that email (Facebook doesn't say whether an email is verified, so it never links), and
anything else becomes a new account.

## Quarkus

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./mvnw quarkus:dev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

The application can be packaged using:

```shell script
./mvnw package
```

It produces the `quarkus-run.jar` file in the `target/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `target/quarkus-app/lib/` directory.

The application is now runnable using `java -jar target/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./mvnw package -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar target/*-runner.jar`.

## Creating a native executable

You can create a native executable using:

```shell script
./mvnw package -Dnative
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./mvnw package -Dnative -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./target/backend-1.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/maven-tooling>.

## Related Guides

- REST ([guide](https://quarkus.io/guides/rest)): Build RESTful web services and APIs using Jakarta REST (formerly
  JAX-RS)
- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): Jackson serialization support for Quarkus
  REST. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it

## Provided Code

### REST

Easily start your REST Web Services

[Related guide section...](https://quarkus.io/guides/getting-started-reactive#reactive-jax-rs-resources)
