# Hotel Management System

A hotel management system for rooms, reservations, check-in and check-out, billing, payments, housekeeping, restaurant, staff, inventory and reports.

The project has two parts that share one MySQL database:

| Part | Folder | Technology | Who uses it |
|------|--------|------------|-------------|
| Desktop application | `src\` | Java 25, JavaFX, JDBC | Hotel staff (reception, accounts, housekeeping, restaurant, manager, administrator) |
| Web application | `hotel-web\` | Java 25, Spring Boot 3.5, Spring Security, Thymeleaf | Customers (register, search, book, pay) and the administrator (admin panel) |

## Documentation

| Topic | Location |
|-------|----------|
| Requirements and planning | [docs/phase1](docs/phase1/Phase1_Requirements_and_Planning.md) |
| UML diagrams | [docs/uml](docs/uml/README.md) |
| Engineering decisions (ADRs) | [docs/adr](docs/adr/README.md) |
| Database schema, setup, demo data | [database/README.md](database/README.md) |
| Desktop setup and build | [docs/phase4](docs/phase4/Phase4_Setup_and_Verification.md) |
| Test and performance report | [docs/phase12](docs/phase12/Phase12_Test_Report.md) |
| Project report | [docs/phase13](docs/phase13/Project_Report.md) |
| Presentation outline | [docs/phase13](docs/phase13/Presentation_Outline.md) |
| Complete source code listing | [docs/FULL-SOURCE-CODE.md](docs/FULL-SOURCE-CODE.md) |

## Requirements

- JDK 25
- Maven 3.9 or newer
- MySQL 8.0 or 8.4 running locally (or on a server you can reach)

## Set up the database

Run these from the `database` folder, in order, as the MySQL root user:

```
mysql -u root -p < 01_schema.sql
mysql -u root -p < 02_reference_data.sql
mysql -u root -p < 03_sample_data.sql
mysql -u root -p < 04_web_extensions.sql
```

`04_web_extensions.sql` adds the customer role, the link between guests and customer accounts, and the hotel contact details used by the web application.

Create the application user described in `database/README.md`.

## Desktop application

1. Copy `db.properties.example` to `%USERPROFILE%\.hotel-management\db.properties` and fill in the database password.
2. Double-click **`Start Hotel Management.bat`**, or run `mvn javafx:run` in the project folder.
3. Sign in with a staff account from the demo list in `database/README.md`, for example `reception` / `Reception@123`.

## Web application

1. Copy `hotel-web\config\application.properties` (create it if missing) and set the database password:

   ```
   spring.datasource.password=your-database-password
   ```

   This file is git-ignored; never commit it.
2. Build the web application once: `mvn -f hotel-web package`
3. Double-click **`Start Web App.bat`**, or run `java -jar hotel-web\target\hotel-web-1.0.0.jar`.
4. Open **http://localhost:8080**.

### Two sign-in areas

- **Administrator login** (`/admin-login`): `admin` / `Admin@123`. Opens the admin panel: dashboard, rooms, reservations, users, payments, hotel information, room types, and password change.
- **Customer login** (`/user-login`): customers create an account on the home page (**Create a customer account**) and then sign in. The customer area lets them view and search rooms, check availability, book a room, view and cancel bookings, and pay.

Staff accounts from the desktop application cannot sign in to the web application; they use the customer or administrator login as their role allows (staff roles are refused on both web logins).

## Tests

- Desktop application: `mvn test` in the project folder (82 tests, including database and GUI tests).
- Web application: build and run with `mvn -f hotel-web package`, then test the sign-in flows in the browser.

## Project layout

```
src\main\java\com\hotelmanagement\   desktop application (ui, service, repository, model, security, report)
src\test\java\...                    desktop tests
hotel-web\src\main\java\com\hotelweb\   web application (config, security, service, web)
hotel-web\src\main\resources\        web pages (templates) and style.css
database\                            SQL scripts, 01 to 04
docs\                                documents, diagrams, decision records, screenshots
Start Hotel Management.bat           launcher for the desktop application
Start Web App.bat                    launcher for the web application
```

## Status

All planned phases are complete. The web application covers the customer and administrator flows listed above. Known limits are listed in [docs/phase13/Project_Report.md](docs/phase13/Project_Report.md) and the web notes below.

**Web application limits:** payment is recorded on the hotel system but no card is charged; refunds are not available online (a paid booking must be cancelled through the hotel); the web application runs on one computer until it is deployed to a server.
