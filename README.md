# Hotel Management System

A desktop hotel management application: rooms, guests, reservations, check-in and check-out, billing, payments, refunds, housekeeping, restaurant orders, staff, inventory and reports.

Built for the OOP Lab Complex Engineering Problem with **Java 21, JavaFX 21, MySQL 8.4, JDBC, Maven**.

## Documentation

| Topic | Location |
|-------|----------|
| Requirements and planning | [docs/phase1](docs/phase1/Phase1_Requirements_and_Planning.md) |
| UML diagrams | [docs/uml](docs/uml/README.md) |
| Engineering decisions (ADRs) | [docs/adr](docs/adr/README.md) |
| Database schema, setup, demo data | [database/README.md](database/README.md) |
| Setup and build | [docs/phase4](docs/phase4/Phase4_Setup_and_Verification.md) |
| Test and performance report | [docs/phase12](docs/phase12/Phase12_Test_Report.md) |
| Project report | [docs/phase13](docs/phase13/Project_Report.md) |
| Presentation outline | [docs/phase13](docs/phase13/Presentation_Outline.md) |

## Requirements

- JDK 21
- Maven 3.9 or newer
- MySQL 8.0 or 8.4 running locally or on the LAN

JavaFX is downloaded by Maven. Nothing else needs installing.

## Set up

1. Create the database (run from the `database` folder):

   ```
   mysql -u root -p < 01_schema.sql
   mysql -u root -p < 02_reference_data.sql
   mysql -u root -p < 03_sample_data.sql
   ```

2. Create an application user (see `database/README.md`), then copy `db.properties.example` to:

   ```
   %USERPROFILE%\.hotel-management\db.properties
   ```

   and fill in the password. This file is never committed.

## Run

```
mvn javafx:run
```

Sign in with one of the demo accounts (listed in `database/README.md`), for example `reception` / `Reception@123`.

## Test

```
mvn test
```

The database tests run only when `db.properties` exists. They skip themselves otherwise. Test data uses dates in 2030 to 2039 and is removed afterwards.

## Build a runnable jar

```
mvn package
java -jar target/hotel-management-system-1.0.0.jar
```

The JavaFX native libraries in `pom.xml` are for Windows. The jar prints a harmless "Unsupported JavaFX configuration" warning at start-up, because JavaFX is on the classpath rather than the module path.

## Project layout

```
src/main/java/com/hotelmanagement/
  config/       database settings
  exception/    custom exceptions (HotelException and subclasses)
  model/        entities, value objects, enums, user and room hierarchies
  repository/   JDBC repositories and the transaction helper
  report/       report template, report library, CSV and PDF export
  security/     BCrypt hashing, sessions, authorization, demo accounts
  service/      business services (permissions, transactions, audit)
  thread/       background task runner and scheduled maintenance job
  ui/           JavaFX shell, sign-in screen and module screens
src/main/resources/css/app.css
src/test/java/...   unit, database, concurrency and workflow tests
database/           SQL scripts and setup guide
docs/               phase documents, UML, ADRs
```

## Status

All planned phases are complete. Known gaps are listed in the [project report](docs/phase13/Project_Report.md#18-limitations).
