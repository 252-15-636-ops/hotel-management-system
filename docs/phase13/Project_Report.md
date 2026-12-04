# Hotel Management System - Project Report

Written for: the OOP Lab evaluator and team members.

**Course:** Object-Oriented Programming Lab, Complex Engineering Problem (CEP).
**Repository:** https://github.com/252-15-636-ops/hotel-management-system (private)

---

## 1. Cover

**Hotel Management System (HMS)**: a desktop application for a single hotel, built with Java 25, JavaFX 25, MySQL 8, JDBC and Maven.

## 2. Abstract

HMS manages rooms, guests, reservations, check-in and check-out, billing, payments, refunds, housekeeping, restaurant orders, staff and inventory from one desktop application. Six roles (administrator, manager, receptionist, accountant, housekeeping, restaurant) see only the screens and data they need. The double-booking problem is solved in the database with a locked booking transaction and a unique room-night key. The system has 38 tables, about 9,000 lines of application code, 69 automated tests (all passing) and recorded performance measurements. Every concurrent booking test ends with exactly one success.

## 3. Introduction

Small hotels often run front desk, housekeeping, restaurant and accounts on separate spreadsheets. Charges are missed, rooms are double-booked and nobody knows the day's revenue until the evening. HMS puts these in one place with rules that are enforced by the code and the database, not by staff memory.

## 4. Problem definition

- Double bookings when two receptionists search the same dates at the same time.
- Restaurant and extra charges that never reach the guest's bill.
- Rooms marked clean or ready when they are not.
- No single view of occupancy, revenue or unpaid balances.
- No audit trail of who changed a booking, a price or a payment.

## 5. Objectives and scope

Objectives O1 to O8 are in [Phase 1](../phase1/Phase1_Requirements_and_Planning.md#3-objectives).

**In scope:** single hotel, desktop app, local or LAN MySQL, eleven modules, PDF and CSV export, audit log.

**Out of scope:** payment gateway, guest-facing booking website, email and SMS, multi-currency, biometric or hardware integration.

## 6. Requirements

- Functional requirements FR-01 to FR-13 are in [Phase 1, section 5](../phase1/Phase1_Requirements_and_Planning.md#5-functional-requirements).
- Non-functional requirements NFR-01 to NFR-13 are in [Phase 1, section 6](../phase1/Phase1_Requirements_and_Planning.md#6-non-functional-requirements).
- The permissions matrix is in [Phase 1, section 7](../phase1/Phase1_Requirements_and_Planning.md#7-user-roles-and-permissions-matrix).

## 7. UML design

Five diagram sets, written in Mermaid so they render on GitHub:

- [Use case diagram](../uml/01-use-case-diagram.md): 21 use cases, 6 actors.
- [Class diagram](../uml/02-class-diagram.md): interfaces, inheritance trees, domain model, services.
- [Sequence diagrams](../uml/03-sequence-diagrams.md): login, room search, conflict prevention, check-out with payment.
- [Activity diagram](../uml/04-activity-diagram.md): check-in to check-out.
- [Architecture diagram](../uml/05-system-architecture.md): layers and the threading boundary.

## 8. System architecture

Model-View-Controller with a service layer and a repository layer:

| Layer | Package | Responsibility |
|-------|---------|----------------|
| View | `ui` | JavaFX screens, shell, dialogs, CSS |
| Controller | screen classes in `ui` | Event handlers; calls services only |
| Service | `service` | Business rules, permissions, transaction boundaries |
| Repository | `repository` | JDBC, prepared statements, row mapping |
| Model | `model` | Entities, value objects, enums, domain rules |
| Cross-cutting | `security`, `exception`, `config`, `thread`, `report` | Authentication, errors, settings, background tasks, exports |

Services are wired by hand through constructors in `AppServices` (ADR-0003). Every service method checks its permission first (`AuthorizationService.require`). Every write runs in one database transaction (`Database.transact`).

## 9. Database design

The schema is in [`database/01_schema.sql`](../../database/01_schema.sql). Main design points:

- **Third normal form**, with a small set of stored aggregates (`invoices.paid_amount`, `invoices.balance_due`) updated in the same transaction as the payment (ADR-0005). Verification check V-03 and V-04 confirm they match.
- **Money** is `DECIMAL(12,2)`. No floating-point types.
- **Double-booking backstop:** `room_nights` has primary key `(room_id, stay_date)`. A second booking for the same room-night is rejected by the database itself (ADR-0002).
- **Check constraints** enforce rules that must hold regardless of code path: stock never negative, check-out after check-in, a check-in requires a verified ID, a completed cleaning task has a completion time.
- **Append-only audit:** `audit_logs` has triggers that reject `UPDATE` and `DELETE`.
- **Snapshots:** restaurant order lines keep their name and price at the time of ordering.

Verification results are in [Phase 3 test results](../phase3/Phase3_Test_Results.md).

## 10. OOP implementation

| Concept | Where | Example |
|---------|-------|---------|
| Encapsulation | All model classes | `Invoice` keeps `paid` private; `applyPayment` is the only way to change it, and it rejects amounts above the balance |
| Inheritance | `User`, `Room`, `Payment` hierarchies | `Receptionist extends User`; `DeluxeRoom extends Room` |
| Polymorphism | `User.dashboardTitle()`, `Payment.validateReference()`, `Room.defaultBedConfiguration()` | Each subclass answers differently when called through the base type |
| Abstraction | `Payment` template method `process()`; `ReportGenerator` template method `generate()` | The final method runs the same steps for every subclass |
| Interfaces | `Authenticatable`, `Payable`, `Searchable<T>`, `Reportable`, `Notifiable` | `Payment implements Payable`; `User implements Authenticatable` |
| Custom exceptions | `exception` package | `RoomNotAvailableException`, `PaymentFailedException`, and six others |
| Value objects | `Money`, `DateRange` | Immutable; `Money` always rounds HALF_UP to two decimals |
| Enums with behaviour | `RoomStatus.canTransitionTo`, `ReservationStatus.canMoveTo` | The transition tables live in one place |

## 11. GUI design

The desktop application has a sign-in screen, then a shell with a sidebar. The sidebar shows only the sections the signed-in role can use. Screens: dashboard (nine figures, two charts, two lists), rooms, guests, reservations (availability search, booking, check-in and check-out), billing (invoices, payments, refunds, charges), housekeeping (tasks and maintenance), restaurant (menu and orders), staff, inventory, reports (seven types, CSV and PDF export) and administration (users, settings, audit log).

Screens are built in code rather than FXML. The reason is that each screen's tables and dialogs are generated from the same helper methods, which kept the number of files down. Screenshots are not included in this repository; take them from the running application for the presentation.

## 12. Exception handling

- Domain rules throw specific checked exceptions (`RoomNotAvailableException`, `PaymentFailedException`, and so on). Each carries a message that can be shown to a user.
- `Database.transact` rolls back on any failure and maps MySQL error codes to plain messages: 1062 (duplicate), 1452 (missing link), 1451 (in use), 3819 (rule violation).
- The UI shows `HotelException.userMessage()` in a dialog. Unexpected errors show a generic message and are written to the log, so no stack trace reaches the user.
- The login refusal (wrong password, locked account) is shown inline on the sign-in screen. The failed-attempt count is saved before the refusal is thrown, so the lockout survives.

## 13. Multithreading

| Work | Thread | Mechanism |
|------|--------|-----------|
| Sign-in, room search, dashboard, reports, exports, bookings | Worker pool (4 daemon threads) | `TaskRunner.run` (JavaFX `Task`) |
| Result handling | JavaFX Application Thread | `setOnSucceeded` / `setOnFailed` |
| Start-up database check and demo accounts | Worker | `TaskRunner` before the sign-in screen appears |
| No-show and overdue-task check | Scheduled daemon thread, every 15 minutes | `MaintenanceScheduler` |
| Idle timeout | JavaFX timeline | `Shell` checks every 30 seconds |

The rule that no UI node is changed from a worker thread is kept by routing every result through `setOnSucceeded` and `setOnFailed`.

## 14. Testing

Full results with test IDs are in [Phase 12 test report](../phase12/Phase12_Test_Report.md).

- 34 unit tests on domain rules (money, dates, room transitions, payments, invoices, reservations, users).
- 5 security tests (BCrypt, password policy), 7 configuration tests.
- 8 authentication tests against the real database, including lockout.
- 2 concurrency tests: 20 simultaneous bookings for the same room in three rounds gives exactly one success each time.
- 6 workflow tests: a full stay from booking to a settled bill, with money checks at each step.
- 5 performance measurements.

Total: 69 tests, all passing.

**Not yet done:** automated GUI click tests. The workflow test covers the same steps at the service layer.

## 15. EP1, EP2, EP3 analysis

- **EP1 (OOP):** demonstrated in section 10 above.
- **EP2 (engineering trade-offs):** six decisions recorded as ADRs: [ADR-0001](../adr/0001-ui-responsiveness-with-background-tasks.md) to [ADR-0006](../adr/0006-reusability-vs-implementation-complexity.md). Each one names the alternatives and the consequences.
- **EP3 (system design):** UML diagrams (section 7), ERD via the schema, the architecture diagram, and the performance evaluation (section 17).

## 16. EA1 and EA2

**EA1 (resources).** JavaFX 25 (desktop UI and charts), MySQL 8.4 (storage and transactions), JDBC with MySQL Connector/J 8.4, HikariCP 5.1 (connection pool), Maven 3.9 (build and dependencies), jBCrypt (password hashing), OpenPDF (PDF export), JUnit 5 (tests), Git and GitHub (version control), Mermaid (diagrams), IntelliJ IDEA or NetBeans (development).

**EA2 (stakeholders).** Hotel management, receptionist, housekeeping, accountant, restaurant staff and guests. Their requirements and workflows are in [Phase 1, sections 8 and 15](../phase1/Phase1_Requirements_and_Planning.md). The feedback loop (scripted role walkthroughs) is planned but has not yet been run with real users. That step needs the team and a classmate playing each role.

## 17. Performance evaluation

| Operation | Mean | p95 |
|-----------|-----:|----:|
| Room search | 1.9 ms | 3.3 ms |
| Reservation creation | 15.3 ms | 21.1 ms |
| Payment processing | 6.3 ms | 11.0 ms |
| Dashboard load | 7.2 ms | 10.5 ms |

The conflict test resolved 50 simultaneous bookings in under 130 ms each round. These are local measurements on one machine.

## 18. Limitations

- Payments are recorded, not processed. Card and mobile payments store only a reference.
- Notifications are in the app only. No email or SMS.
- The currency code (`BDT`) and the sample prices are placeholders.
- Demo passwords are fixed in `DemoAccountSeeder` for the lab. A real deployment must remove the seeder and set passwords individually.
- The UI is built in code, not FXML. The layout is harder to restyle in a visual editor.
- No dark theme yet.
- No automated GUI tests.
- `DatabaseOperationException` has no dedicated automated test.
- Database credentials are stored in a file in the user's home folder, not in an OS credential store.
- The app assumes one workstation per user at a time. It does not block two sessions on different machines.

## 19. Future work

- Dark theme and FXML conversion for the main screens.
- GUI tests with TestFX.
- Payment gateway integration behind the existing `Payment` interface.
- Email and SMS notifications through the existing `Notifiable` interface.
- Per-room housekeeping rota and staff scheduling.
- Multi-property support with a `hotel_id` column.
- Backup and restore script around `mysqldump`.

## 20. References

- Oracle. *Java Platform, Standard Edition 21 Documentation*. https://docs.oracle.com/en/java/javase/21/
- OpenJFX. *JavaFX 25 Documentation*. https://openjfx.io/
- Oracle. *MySQL 8.4 Reference Manual*: InnoDB locking, transaction isolation, check constraints. https://dev.mysql.com/doc/refman/8.4/en/
- MySQL Connector/J Developer Guide. https://dev.mysql.com/doc/connector-j/8.4/en/
- HikariCP. https://github.com/brettwooldridge/HikariCP
- jBCrypt. https://www.mindrot.org/projects/jBCrypt/
- OpenPDF. https://github.com/LibrePDF/OpenPDF
- Gamma, E. et al. *Design Patterns*. Addison-Wesley, 1994 (template method, strategy, factory).
- Nygard, M. *Documenting Architecture Decisions* (ADR format). https://cognitect.com/blog/2011/11/15/documenting-architecture-decisions
