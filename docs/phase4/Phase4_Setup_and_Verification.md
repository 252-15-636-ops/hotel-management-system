# Phase 4 - Project Structure, Maven, Configuration

Written for: team members setting up the project on a new machine.

## What was built

- `pom.xml`: Java 25, JavaFX 25.0.5.1, MySQL Connector/J 8.4.0, HikariCP 5.1.0, jBCrypt 0.4, OpenPDF 1.3.30, JUnit 5, Mockito. Plugins: compiler, surefire, `javafx-maven-plugin` (run), `maven-shade-plugin` (runnable jar).
- `src/main/java/com/hotelmanagement/Main.java`: JavaFX window. Checks the database in a background `Task` (ADR-0001), so the window opens before the check finishes.
- `config/DatabaseConfig.java`: immutable connection settings. Lookup order: `-Dhms.config`, then `%USERPROFILE%\.hotel-management\db.properties`, then environment variables. The password is never printed.
- `repository/ConnectionManager.java`: HikariCP pool, lazily created. The only singleton in the data layer.
- `exception/HotelException.java` and `DatabaseOperationException.java`: the exception base and the database category.
- Tests: `DatabaseConfigTest` (7 unit tests), `ConnectionManagerDbTest` (2 integration tests against the live schema, skipped if no credentials file).
- `db.properties.example`: template with no real secrets.

Package layout created so far: `config`, `exception`, `repository`. The remaining packages (`controller`, `model`, `service`, `dao`, `security`, `util`, `thread`, `report`, `validation`) are added in Phases 5 to 11.

## Verification

| Check | Command | Result |
|-------|---------|--------|
| Compile and all tests | `mvn -B test` | BUILD SUCCESS, 9 tests, 0 failures |
| Database connectivity | `ConnectionManagerDbTest` | Pass: connects to `hotel_management`, 32 rooms present |
| Application starts | `mvn javafx:run` | Window opens; no exception in the log during 75 seconds of runtime |

## Issue found and fixed

The first database test failed with `Public Key Retrieval is not allowed`. MySQL 8 uses `caching_sha2_password` by default, and the URL had `allowPublicKeyRetrieval=false` with no TLS. The fix is `sslMode=REQUIRED`, which encrypts the connection and avoids the public-key exchange. This is now the URL in `db.properties.example` and `database/README.md`.

## Setup on a new machine

Requirements: JDK 25, Maven 3.9+, MySQL 8.x.

1. Start MySQL and run the three scripts in `database/` (see `database/README.md`).
2. Create `%USERPROFILE%\.hotel-management\db.properties` from `db.properties.example`.
3. From the project root:
   - Tests: `mvn test`
   - Run the app: `mvn javafx:run`
   - Runnable jar: `mvn package`, then `java -jar target/hotel-management-system-1.0.0.jar`

JavaFX needs no separate install: Maven downloads it.
