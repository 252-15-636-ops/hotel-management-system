# Hotel Management System (HMS) - Phase 1: Requirement Analysis and System Planning

Written for: the OOP Lab team and the course evaluator, as the baseline for Phase 2 onward.

**Status:** Phase 1 complete, awaiting approval before Phase 2.

---

## 0. Input notes

- The uploaded "OOP Lab Project Guideline" was not found in `E:\Hotel Management`. EP1/EP2/EP3/EA1/EA2 mappings below follow the descriptions in the project brief. Please check them against the guideline PDF and tell me about any differences.
- The folder was empty at the start of this phase.
- No Java, Maven, MySQL or Git is installed on this machine yet. Setup is covered in Phase 4.

---

## 1. Project Overview

A desktop Hotel Management System built with Java 25, JavaFX, MySQL and JDBC, using an MVC architecture. It covers the daily operations of a single hotel:

- Rooms and their status
- Guests
- Reservations
- Check-in and check-out
- Billing and payments
- Housekeeping
- Restaurant orders
- Staff
- Inventory
- Reports

Access is controlled by role. The application is a single installable desktop app that connects to a local or LAN MySQL server.

---

## 2. Problem Statement

Small and mid-sized hotels often run front desk, housekeeping, restaurant, accounts and stock on separate spreadsheets or paper logs. This causes:

- Double bookings for the same room and dates.
- Charges (restaurant, minibar, extra services) that are never added to the guest's bill.
- Rooms that are marked clean or ready when they are not.
- No single view of occupancy, revenue or outstanding payments.
- No audit trail of who changed a booking, a payment or a price.

The HMS replaces these with one role-aware application backed by one transactional database.

---

## 3. Objectives

| ID | Objective |
|----|-----------|
| O1 | Prevent double booking under concurrent use, with database-enforced consistency. |
| O2 | Keep the room lifecycle (Available, Reserved, Occupied, Cleaning, Maintenance) consistent through validated transitions. |
| O3 | Calculate room, service, tax and discount amounts with exact decimal arithmetic. |
| O4 | Enforce role-based permissions in both the UI and the service layer. |
| O5 | Demonstrate the required OOP concepts (encapsulation, inheritance, polymorphism, abstraction, interfaces, custom exceptions, multithreading, event handling) in working code. |
| O6 | Provide a dashboard and reports driven by real database queries. |
| O7 | Keep an audit log of sensitive operations. |
| O8 | Run on a standard university PC (Windows, 8 GB RAM, MySQL 8 locally). |

---

## 4. Scope

### 4.1 In scope

- Desktop app only (JavaFX). No web or mobile front end.
- Single hotel, single property. No multi-branch support.
- Local or LAN MySQL database.
- Modules listed in section 5 (FR-01 to FR-11).
- PDF and CSV export of reports and invoices.
- Light and dark themes.
- Automated tests (unit, integration, database, GUI workflow, concurrency).

### 4.2 Out of scope (documented as limitations)

- Real payment gateway integration. Card and mobile payments are recorded, not charged. Each `Payment` records the method and reference only.
- Online booking portal for guests.
- Email or SMS delivery. Notifications are in-app only.
- Biometric or hardware integration (door locks, POS terminals, card readers).
- Payroll tax rules by country. Salary is stored and reported, not computed for statutory deductions.
- Multi-currency. One currency, set in hotel settings.
- Cloud hosting and backups beyond a documented `mysqldump` procedure.

### 4.3 Assumptions

- Each hotel workstation has one user at a time.
- Check-in and check-out times come from hotel settings (default 14:00 and 12:00).
- Tax is a single configurable percentage (default 10%) applied to room and service charges.
- Prices are stored in the currency's minor unit as `DECIMAL(12,2)`.

---

## 5. Functional Requirements

Priority: **M** = must have for the EP demonstration, **S** = should have, **C** = could have if time allows.

### FR-01 Authentication and Access Control (M)

- Login with username and password. Passwords are stored as BCrypt hashes.
- Lock an account after 5 consecutive failed attempts for 15 minutes.
- Session timeout after 30 minutes of inactivity; the user is returned to the login screen.
- Admin can create, deactivate and reset users and assign roles.
- Every screen and service method checks the caller's permission.

### FR-02 Dashboard (M)

Shows real-time counts and charts, all loaded asynchronously:

- Total, available, occupied, reserved, cleaning and maintenance rooms.
- Today's check-ins and check-outs.
- Total revenue (period selectable), pending payments.
- Monthly revenue chart (bar) and occupancy chart (line or pie).
- Recent reservations and recent audit activities.

### FR-03 Room Management (M)

- Create, update, view and deactivate rooms (soft delete only; a room with history cannot be hard-deleted).
- Fields: room number (unique), floor, room type, capacity, bed configuration, base price, amenities, images, status, maintenance flag.
- Room types: Standard, Deluxe, Super Deluxe, Executive, Suite, Presidential Suite.
- Statuses: Available, Reserved, Occupied, Cleaning, Maintenance.
- Allowed status transitions are defined in one place (section 8.3) and enforced by the service layer.

### FR-04 Guest Management (M)

- Register and edit guests: full name, phone, email, address, nationality, passport or NID number (unique per type).
- Guest profile shows booking history, previous stays and outstanding balance.
- A guest with an open bill cannot be deleted.

### FR-05 Reservations (M)

- Search available rooms by date range, room type and capacity.
- Create reservations with one or more rooms, check-in and check-out dates, and special requests.
- Discount as a percentage or fixed amount, with a reason recorded.
- Calculated total: nightly rate x nights, less discount, plus tax (calculated at invoice time, shown as an estimate at booking time).
- Modify dates or rooms, subject to availability.
- Cancel with a confirmation number retained for history.
- Confirmation number format: `HMS-YYYYMMDD-NNNN`.
- Status: Pending, Confirmed, Checked-In, Checked-Out, Cancelled, No-Show.

### FR-06 Check-in and Check-out (M)

- Check-in: verify the reservation is Confirmed, the guest has valid ID on file, and the assigned room is Reserved or Available. Record the check-in time, set the room to Occupied.
- Check-out: compute room charges (per night), add restaurant and service charges, apply discounts, apply tax, produce a final invoice, record payment (full or partial), set the room to Cleaning and the reservation to Checked-Out.
- Early check-out and late check-out are supported with a recalculated room charge.

### FR-07 Billing and Payments (M)

- Invoices with line items (room, service, restaurant, discount, tax).
- Partial and full payments. Outstanding balance is always `total - sum(payments) + sum(refunds)`.
- Payment methods: Cash, Card, Bank Transfer, Mobile Financial Services.
- Refunds linked to a payment and requiring a reason. Only Accountant or Admin can refund.
- Payment history per invoice and per guest.

### FR-08 Housekeeping and Maintenance (S)

- Create cleaning tasks for rooms, assign them to Housekeeping staff, set a schedule.
- Housekeeping staff see only their assigned rooms and can mark tasks as In Progress or Done.
- Completing a cleaning task moves the room from Cleaning to Available (if no other reservation needs it).
- Maintenance requests with priority (Low, Medium, High, Urgent). A room with an open urgent request moves to Maintenance.
- Notification when a room becomes ready.

### FR-09 Restaurant and Room Service (S)

- Menu categories and menu items with price and availability flag.
- Create orders for a walk-in table or for an occupied room.
- Order status: Placed, Preparing, Served, Cancelled.
- Room orders post a `restaurant` line item to the guest's open invoice.

### FR-10 Staff Management (S)

- Employees linked to a user account (optional) and a department.
- Designation, salary (monthly), joining date and status.
- Attendance (daily check-in/out per employee, one row per employee per day).
- Leave requests with Pending, Approved and Rejected states.
- Performance records (score, period, comment) written by Manager.

### FR-11 Inventory (C)

- Inventory items with category, unit, reorder level and current quantity.
- Suppliers.
- Stock-in and stock-out transactions. Quantity cannot go negative.
- Low-stock list on the dashboard.

### FR-12 Reports and Analytics (M)

- Revenue: daily, weekly, monthly, annual, with date filters.
- Room occupancy by date range.
- Booking history, guest history.
- Payments and outstanding payments.
- Staff attendance.
- Inventory status.
- Export to PDF and CSV. Reports run as background tasks.

### FR-13 Audit Log (M)

Records user, action, entity type, entity id, timestamp and a short detail for: login, logout, failed login, room and price change, reservation create/modify/cancel, check-in, check-out, payment, refund, user and role change.

---

## 6. Non-Functional Requirements

| ID | Category | Requirement |
|----|----------|-------------|
| NFR-01 | Performance | Room availability search returns in under 500 ms for 1,000 rooms and 10,000 reservations. |
| NFR-02 | Performance | Dashboard fully loads in under 2 s on a warm database. |
| NFR-03 | Responsiveness | No JavaFX scene-graph change from a non-FX thread. Any operation longer than 200 ms runs in a `Task` or `Service`. |
| NFR-04 | Consistency | Reservation creation and room status changes happen in a single database transaction. |
| NFR-05 | Concurrency | Two concurrent bookings for the same room and overlapping dates: exactly one succeeds. |
| NFR-06 | Security | BCrypt cost factor 12. Prepared statements only. No credentials in source. |
| NFR-07 | Security | Sensitive financial data (payments, refunds, salaries) readable only by Admin, Manager and Accountant. |
| NFR-08 | Usability | Every form validates input inline. Destructive actions need confirmation. |
| NFR-09 | Maintainability | Layers are separated (UI, service, repository/DAO, model). No SQL in controllers. |
| NFR-10 | Portability | Runs on Windows 10/11 with JDK 25, JavaFX 25 and MySQL 8.0+. |
| NFR-11 | Reliability | Failed DB operations roll back and surface a `DatabaseOperationException` with a user-readable message. |
| NFR-12 | Testability | Services accept repository interfaces so unit tests can use fakes. |
| NFR-13 | Accessibility | Minimum contrast ratio 4.5:1 in both themes; keyboard navigation for main forms. |

---

## 7. User Roles and Permissions Matrix

Legend: **F** = full (create/read/update/delete), **R** = read, **W** = create and update, **O** = own or assigned records only, **-** = no access.

| Module | Admin | Manager | Receptionist | Accountant | Housekeeping | Restaurant |
|--------|:-----:|:-------:|:------------:|:----------:|:------------:|:----------:|
| Users and roles | F | - | - | - | - | - |
| Hotel settings | F | R | - | R | - | - |
| Dashboard | F | F | R | R | R (rooms only) | R (orders only) |
| Rooms | F | W | R | R | R + update status | R |
| Room types and prices | F | W | R | R | - | - |
| Guests | F | R | W | R | - | R (name only) |
| Reservations | F | R | W | R | - | - |
| Check-in / Check-out | F | R | F | R | - | - |
| Invoices | F | R | W | F | - | R (add charges) |
| Payments | F | R | W | F | - | - |
| Refunds | F | R | - | F | - | - |
| Housekeeping tasks | F | W | R | - | O (own tasks) | - |
| Maintenance requests | F | W | W | - | W (create), R | - |
| Menu | F | W | - | - | - | W |
| Restaurant orders | F | R | R | - | - | F |
| Employees | F | W | - | R (salary) | - | - |
| Attendance and leave | F | W | - | R | O (own) | O (own) |
| Performance records | F | W | - | - | - | - |
| Inventory and suppliers | F | W | - | R | - | W (stock-out) |
| Reports | F | F | R (occupancy, bookings) | F (financial) | - | R (restaurant) |
| Audit log | F | R | - | R | - | - |

Notes:

- Manager reports and financial figures are read-only. Refunds need Accountant or Admin.
- Admin can override any restriction and this is recorded in the audit log.
- Enforcement happens in two places: the UI hides or disables controls, and every service method calls `AuthorizationService.require(...)`. The UI is not the only guard.

---

## 8. Main System Workflows

### 8.1 Booking to check-out (happy path)

1. Receptionist searches availability for dates and room type.
2. Receptionist selects guest (or registers a new guest).
3. System creates reservation in `Confirmed` state and reserves the room rows inside one transaction (section 9.2).
4. On arrival, receptionist opens the reservation and checks in. Room becomes `Occupied`.
5. Restaurant staff post orders to the room. Each order adds a line item to the open invoice.
6. At departure, receptionist opens check-out. System builds the invoice (nights, services, restaurant, discount, tax).
7. Receptionist or accountant records payment. If the balance is zero, the invoice is `Paid`.
8. Room moves to `Cleaning`. A housekeeping task is created automatically.
9. Housekeeping marks the task Done. Room returns to `Available`.

### 8.2 Booking conflict

1. Two receptionists search the same dates and both see Room 201 as available.
2. Both submit a reservation.
3. The first transaction locks the room row (`SELECT ... FOR UPDATE`), finds no overlap, inserts, commits.
4. The second transaction waits on the lock, then re-checks overlap, finds the first booking, rolls back and raises `RoomNotAvailableException`.
5. The second receptionist sees a message and the search results refresh.

### 8.3 Room status transitions

```
Available   -> Reserved, Occupied, Maintenance
Reserved    -> Occupied, Available (on cancel), Maintenance
Occupied    -> Cleaning, Maintenance
Cleaning    -> Available, Maintenance
Maintenance -> Available, Cleaning
```

Any other transition raises `InvalidRoomStatusTransitionException` (a subclass of `InvalidReservationException` is not appropriate; this is added as a new custom exception, see section 10.4).

### 8.4 Payment and refund

1. Accountant opens an invoice with outstanding balance.
2. Records a payment (method, amount, reference). Amount must be greater than 0 and not exceed the outstanding balance.
3. On a refund, the accountant selects the payment, enters an amount not exceeding the refundable balance and a reason.
4. Both operations are one transaction. Balance and invoice status are updated in the same commit.

### 8.5 Housekeeping

1. Check-out creates a `CLEANING` task for the room.
2. Manager assigns the task to a housekeeping employee.
3. Housekeeping sees "My Rooms", starts and finishes the task.
4. Maintenance requests raised by housekeeping appear on the manager's dashboard.

### 8.6 Background jobs

- Nightly maintenance check (runs on app start and every 15 minutes while open): marks reservations with past check-out date as No-Show if not checked in, flags rooms stuck in Cleaning for more than 4 hours.
- Dashboard refresh every 60 seconds.
- Report generation on demand.

---

## 9. Proposed Technology Architecture

### 9.1 Stack

| Layer | Technology | Purpose |
|-------|-----------|---------|
| Language | Java 25 (LTS) | Records, sealed types, pattern matching, virtual-thread-ready. |
| UI | JavaFX 25 (FXML, CSS) | Desktop UI, scene graph, controls, charts. |
| Charts | JavaFX `BarChart`, `LineChart`, `PieChart` | Dashboard and reports. |
| Database | MySQL 8.0 (InnoDB) | Transactions, row locks, foreign keys, JSON-free normalized schema. |
| Connectivity | JDBC (MySQL Connector/J 8.x) | Prepared statements, connection pooling via HikariCP. |
| Pooling | HikariCP | Fast, well-known connection pool. |
| Security | jBCrypt (`org.mindrot:jbcrypt`) | Password hashing. |
| Reports | OpenPDF (`com.github.librepdf:openpdf`) for PDF; `java.nio` for CSV | Export of invoices and reports. |
| Testing | JUnit 5, Mockito | Unit and integration tests. |
| Build | Maven 3.9+ | Dependencies, plugins (`javafx-maven-plugin`, `maven-surefire`, `maven-shade` or `jlink` optional). |
| Logging | `java.util.logging` | Zero extra dependency. |
| VCS | Git and GitHub | Branching per phase, tags for milestones. |
| Modelling | draw.io or StarUML | UML diagrams (Phase 2). |

### 9.2 Why these choices

- **MySQL with InnoDB and `FOR UPDATE`** gives row-level locks and ACID transactions. A PostgreSQL exclusion constraint on date ranges would be stronger, but the lab expects MySQL, so the room-lock pattern is used instead (section 9.3).
- **HikariCP** avoids opening a connection per query, which matters for dashboard loads that run several queries in parallel.
- **OpenPDF** is a maintained fork of iText 2 under LGPL/MPL, avoiding the AGPL terms of current iText. It is simple enough for invoices.
- **Maven** keeps the project buildable from IntelliJ, NetBeans or the command line.

### 9.3 Booking concurrency strategy

- Overlap rule for reservations: `existing.check_in < new.check_out AND existing.check_out > new.check_in`, only for reservations in active states (Pending, Confirmed, Checked-In).
- Inside one transaction:
  1. `SELECT id FROM rooms WHERE id IN (...) FOR UPDATE` (locks the room rows, in ascending id order to avoid deadlocks).
  2. Run the overlap query on `reservation_rooms` joined with `reservations`.
  3. Insert reservation and `reservation_rooms` rows.
  4. Commit.
- A unique key on `(room_id, stay_date)` in a `room_nights` table is an alternative. It is simpler to enforce but adds one row per room-night. Chosen: **room_nights** for hard guarantee, see section 10.2.

### 9.4 Architecture diagram (textual)

```
+---------------------------- JavaFX UI (View) ----------------------------+
|  FXML views  |  CSS themes  |  Reusable components (DataTable, Toast)   |
+------------------------------|--------------------------------------------+
                               | (controllers call services only)
+------------------------------v--------------------------------------------+
|  Controllers (Controller layer)  - event handlers, binding, validation  |
+------------------------------|--------------------------------------------+
                               |
+------------------------------v--------------------------------------------+
|  Services (business logic)  - transactions, permissions, calculations    |
|  Background: thread.TaskRunner, ReportService, DashboardService          |
+------------------------------|--------------------------------------------+
                               |
+------------------------------v--------------------------------------------+
|  Repositories / DAOs  - JDBC, prepared statements, mapping              |
+------------------------------|--------------------------------------------+
                               |
+------------------------------v--------------------------------------------+
|  MySQL 8 (InnoDB)  - schema, FKs, indexes, audit_logs                    |
+--------------------------------------------------------------------------+

Cross-cutting: security (auth, BCrypt, session), exception, util, config (DB creds from file)
```

---

## 10. OOP Design Plan (EP1 Mapping)

### 10.1 Class hierarchies

```
<<interface>> Authenticatable
<<interface>> Payable
<<interface>> Searchable<T>
<<interface>> Reportable
<<interface>> Notifiable

abstract class BaseEntity          (id, createdAt, updatedAt)
abstract class User implements Authenticatable
    Administrator, Manager, Receptionist, Accountant, HousekeepingStaff, RestaurantStaff

abstract class Payment implements Payable       (amount, method, reference, paidAt)
    CashPayment, CardPayment, BankTransferPayment, MobilePayment

abstract class Notifier implements Notifiable   (send, format)
    InAppNotifier, LogNotifier, (optional) EmailNotifier stub

abstract class Room extends BaseEntity          (number, floor, status)
    StandardRoom, DeluxeRoom, SuperDeluxeRoom, ExecutiveRoom, SuiteRoom, PresidentialSuite
    (room category is a strategy for pricing and amenities)

abstract class ReportGenerator implements Reportable
    RevenueReport, OccupancyReport, PaymentReport, AttendanceReport, InventoryReport

interface PricingStrategy
    StandardPricing, WeekendPricing, LongStayDiscountPricing
```

### 10.2 Where each concept is demonstrated

| Concept | Where used | Why this is meaningful |
|---------|-----------|------------------------|
| Encapsulation | All model classes; `Money` value object; `DateRange` value object | Invariants (e.g. check-out after check-in, non-negative amounts) enforced in constructors and setters. |
| Inheritance | `User` tree, `Payment` tree, `Room` tree | Shared behaviour (login, status) in base; role or type specifics in subclass. |
| Polymorphism | `payment.process()`, `user.getPermissions()`, `report.generate()`, `PricingStrategy.price()` | Caller does not branch on type; dynamic dispatch chooses the implementation. |
| Abstraction | `BaseEntity`, `Payment`, `ReportGenerator`, `User` | Template-method pattern for report pipeline (`collect`, `format`, `export`). |
| Interfaces | `Payable`, `Searchable<T>`, `Reportable`, `Notifiable`, `Authenticatable` | Allow services to work with any implementation; testable through fakes. |
| Custom exceptions | See 10.4 | Meaningful error categories instead of generic `Exception`. |
| Multithreading | `thread` package; `Task`/`Service` wrappers | DB calls and reports off the FX thread (section 11). |
| Event-driven | Button, table selection, combo-box and text-field listeners; `ObservableList` bindings | Standard JavaFX event model; dashboard refresh via `Timeline`. |

### 10.3 Core domain classes (first pass)

- Model: `Guest`, `Room`, `RoomType`, `Reservation`, `ReservationRoom`, `Invoice`, `InvoiceItem`, `Payment`, `Refund`, `Employee`, `Department`, `Attendance`, `Leave`, `MenuItem`, `MenuCategory`, `RestaurantOrder`, `RestaurantOrderItem`, `HousekeepingTask`, `MaintenanceRequest`, `InventoryItem`, `Supplier`, `StockTransaction`, `AuditLog`, `HotelSettings`.
- Value objects (immutable, `record` where practical): `Money` (BigDecimal, 2 dp, HALF_UP), `DateRange`, `ConfirmationNumber`, `PhoneNumber`, `Email`.
- Services: `AuthService`, `AuthorizationService`, `RoomService`, `GuestService`, `ReservationService`, `CheckInService`, `CheckOutService`, `BillingService`, `PaymentService`, `RefundService`, `HousekeepingService`, `MaintenanceService`, `RestaurantService`, `StaffService`, `InventoryService`, `ReportService`, `DashboardService`, `AuditService`, `NotificationService`.

### 10.4 Custom exceptions

| Exception | Raised when |
|-----------|-------------|
| `RoomNotAvailableException` | Overlap detected at booking or check-in. |
| `InvalidReservationException` | Dates invalid, no rooms selected, reservation in a wrong state for the action. |
| `InvalidRoomStatusTransitionException` | Requested room status change is not allowed (added in this phase). |
| `PaymentFailedException` | Payment amount invalid, exceeds balance, or the method is unsupported. |
| `AuthenticationException` | Bad credentials, locked account, expired session. |
| `AuthorizationException` | User lacks permission for the action (added in this phase). |
| `DatabaseOperationException` | Any `SQLException` wrapped at the repository boundary. |
| `ValidationException` | Input fails validation (added in this phase, used by `validation` package). |

Exception chain: repository throws `DatabaseOperationException` -> service catches only domain-relevant failures, rolls back, re-throws -> controller maps to a user message and an alert.

### 10.5 Patterns

- **Repository** for each aggregate root (DAO implementations behind interfaces).
- **Service layer** for transaction boundaries and business rules.
- **Strategy** for pricing and payment processing.
- **Template method** for reports and exports.
- **Observer** via JavaFX properties for live UI updates.
- **Singleton (controlled)** for `ConnectionManager` (the Hikari pool) and `SessionContext`.

---

## 11. Threading Model

| Operation | Thread | Mechanism |
|-----------|--------|-----------|
| Login | Background | `Task<User>` |
| Room search | Background | `Service<List<Room>>` |
| Dashboard load | Background, parallel queries | `Task` per widget group, results merged on FX thread |
| Report generation and export | Background | `Task<Path>` with progress property |
| Nightly maintenance check | Scheduled daemon | `ScheduledExecutorService` with `Platform.runLater` for UI notice |
| Notifications | Background to FX thread | `Platform.runLater` only from the notifier |

Rule enforced by code review and by a `FxThreadGuard` utility used in tests: no `Node` or `Property` write outside the FX thread.

---

## 12. Engineering Analysis (EP2 Mapping)

| Trade-off | Decision | Reasoning |
|-----------|----------|-----------|
| 1. Performance vs. UI responsiveness | Every DB call that can exceed 200 ms runs in a `Task`. Dashboard queries run in parallel. Small lookups stay synchronous. | Avoids both a frozen UI and the overhead of threading trivial reads. |
| 2. Consistency vs. concurrent bookings | Row locks on rooms (`FOR UPDATE`) inside one transaction, plus `room_nights` unique key as a backstop. | Pessimistic locking gives exactly-one-winner semantics. The unique key guards against a future code path that skips the lock. Cost: short lock waits, acceptable at hotel scale. |
| 3. Modularity vs. complexity | Layered packages with interfaces only where a second implementation is realistic (repositories for testing, payments, reports, pricing). | Full hexagonal architecture would add ceremony without benefit for one hotel. |
| 4. Security vs. convenience | BCrypt, lockout after 5 failures, 30-minute idle timeout, role checks everywhere. No "remember me". | Hotel desks are shared; the timeout limits exposure. Convenience cost is one re-login per session. |
| 5. Normalization vs. query performance | 3NF for transactional tables. Denormalized `invoices.total_amount` and `reservations.paid_amount`, updated in the same transaction as the payment. Indexes on dates and status. | Dashboard totals become single-row reads. Consistency maintained by transactional update, verified in tests. |
| 6. Reusability vs. implementation complexity | Generic `DataTable` component and `Searchable<T>` used by all list screens. No generic framework for CRUD. | Gives reuse where screens are very similar, avoids over-abstracting the forms, which differ. |

Each decision will be recorded as an ADR (`docs/adr/`) in Phase 2.

---

## 13. System Design Plan (EP3 Mapping)

| Deliverable | Phase | Tool |
|-------------|-------|------|
| Use case diagram | 2 | draw.io / StarUML |
| Class diagram (domain, services, repositories) | 2 | StarUML |
| Sequence diagrams: booking, check-out, payment, login | 2 | StarUML |
| Activity diagram: check-in to check-out | 2 | StarUML |
| ERD | 3 | MySQL Workbench (exported PNG) |
| System architecture diagram | 2 | draw.io |

Performance evaluation plan (recorded in Phase 12):

| Test | Metric | Method |
|------|--------|--------|
| Room search | Mean and p95 latency | 1,000 rooms, 10,000 reservations, 100 repeated queries |
| Reservation creation | Latency, throughput | 500 sequential bookings, 20 threads concurrent |
| Booking conflict prevention | Exactly-one-winner rate | 50 threads, same room and dates, 20 repetitions |
| Payment processing | Latency, balance correctness | 1,000 random partial payments, reconcile balances |
| Dashboard loading | Time to first paint and to full data | Cold and warm runs, 10 each |

---

## 14. Resources and Tools (EA1 Mapping)

| Resource | Purpose in this project |
|----------|------------------------|
| JavaFX 25 | Desktop GUI, FXML, CSS, charts, `Task`/`Service`. |
| MySQL 8.0 | Relational storage, transactions, row locks. |
| JDBC (Connector/J) | Database access with prepared statements. |
| HikariCP | Connection pooling. |
| Maven | Dependency management and build. |
| IntelliJ IDEA or NetBeans | Development, debugging, FXML preview. |
| Git and GitHub | Version control, branch per phase, tags for milestones. |
| StarUML / draw.io | UML and architecture diagrams. |
| MySQL Workbench | ERD and schema review. |
| jBCrypt | Password hashing. |
| OpenPDF | PDF invoices and reports. |
| JUnit 5, Mockito | Automated testing. |
| JavaFX Charts | Dashboard and report charts. |

Each entry will be documented in the report with version, install step and one-line justification.

---

## 15. Stakeholder Analysis (EA2 Mapping)

| Stakeholder | Key needs | Workflow they drive | Requirement examples |
|-------------|-----------|--------------------|----------------------|
| Hotel management (Admin, Manager) | Overview, control, staff oversight | Dashboard, reports, settings | Live occupancy; monthly revenue; permission control |
| Receptionist | Fast booking, no double booking | Search, book, check-in/out | Search under 500 ms; clear conflict message |
| Housekeeping staff | Clear list of rooms to clean | Assigned tasks, maintenance reports | "My Rooms" view; one-click status update |
| Accountant | Accurate bills, refunds, reports | Invoice, payment, refund, financial report | Exact decimal math; refund reason mandatory |
| Restaurant staff | Quick orders, charges reach the bill | Menu, orders, room posting | Order posts to open invoice |
| Guests (indirect) | Correct bill, correct booking | Experience through staff | No wrong charges; confirmation number |

### 15.1 Planned feedback loop

- After Phase 5 (models) and Phase 9 (UI), each stakeholder role is walked through one scripted workflow with a classmate playing that role. Feedback is logged in `docs/feedback/` and each change is referenced in the report under "feedback-based improvements".
- Team responsibilities to be assigned by the team (placeholder table in `docs/team.md` in Phase 2).

---

## 16. Database Scope (preview for Phase 3)

Adjustments to the brief's suggested table list:

- **Added:** `room_images`, `room_nights` (booking-conflict backstop), `notifications`, `hotel_settings`, `user_sessions` (optional), `login_attempts` (for lockout), `employee_user_link` is merged into `employees.user_id`.
- **Clarified:** `housekeeping_tasks` holds assignments; no separate assignment table.
- **Denormalized totals:** `invoices.paid_amount`, `invoices.balance_due`, `reservations.discount_amount` for fast dashboards, updated in the same transaction.
- **Money:** `DECIMAL(12,2)` everywhere. No `FLOAT` or `DOUBLE`.
- **Indexes:** `reservations(check_in_date, check_out_date, status)`, `room_nights(room_id, stay_date)` unique, `invoices(guest_id, status)`, `audit_logs(created_at)`, `payments(invoice_id)`.
- **Charset:** `utf8mb4` with `utf8mb4_unicode_ci`.

Full schema is delivered in Phase 3.

---

## 17. Non-Functional Testing Targets

- Unit test coverage of service and model packages: 80% line coverage target (reported by JaCoCo).
- Every custom exception covered by at least one test.
- Every role check covered by one allowed and one denied test.

---

## 18. Proposed Development Roadmap

Each phase ends with a Git tag (`phase-N`), a short run/test note, and an explicit approval gate.

| Phase | Deliverable | Exit criteria |
|-------|-------------|---------------|
| 1 | This document | Approved by you. |
| 2 | Use case, class, sequence, activity, architecture UML; ADRs for the six EP2 trade-offs | Diagrams committed under `docs/uml/`. |
| 3 | MySQL schema, constraints, indexes, sample data, `room_nights` backstop | Scripts run cleanly on a fresh MySQL 8 instance. |
| 4 | Maven project, folder structure, config loader, DB connection test, empty JavaFX window | `mvn javafx:run` opens the window; DB test passes. |
| 5 | Model classes, value objects, interfaces, enums, custom exceptions | Compiles; model unit tests pass. |
| 6 | DAOs and repositories with prepared statements | Repository integration tests against a test schema pass. |
| 7 | Service layer with transactions and business rules | Service tests pass, including booking conflict test. |
| 8 | Login, sessions, lockout, BCrypt, permission checks | Permission tests for all roles pass. |
| 9 | Main window, sidebar, dashboard shell, theme, reusable components | Navigation works for each role; dashboard loads async. |
| 10 | Modules: rooms, guests, reservations, check-in/out, billing, housekeeping, restaurant, staff, inventory, reports | Every button has a handler; end-to-end workflow in section 8.1 works. |
| 11 | Background tasks, notifications, nightly maintenance job | UI never blocked; threading check passes. |
| 12 | Tests (unit, integration, DB, GUI workflow, exception, concurrency) and performance evaluation | Test report with Test ID, scenario, input, expected, actual, status; metrics recorded. |
| 13 | Report, presentation outline, README, setup guide, screenshots | Report draft reviewed by you. |

### 18.1 Priority if time is limited

Build in this order and stop at a clean boundary if needed: Phases 1-8, then reservations, check-in/out, billing, dashboard and rooms (core EP demo). Restaurant, staff, inventory and advanced reports are the first to be cut, and each is documented as a limitation rather than left half-working.

---

## 19. Open Questions for You

1. Please share the OOP Lab guideline PDF (or paste the EP/EA section) so I can check the mapping in sections 10, 12, 13 and 14.
2. Team size and split of work (affects Phase 9-10 planning).
3. Does your lab require JavaFX 25 specifically, or is a newer LTS acceptable?
4. Is MySQL 8 already available on the lab machines, or should the app bundle a Docker-based MySQL for the demo?
5. Currency symbol and default tax rate for the demo data.
6. Confirm that email and SMS are out of scope (as assumed in section 4.2).

---

## 20. Summary of Decisions Made in This Phase

- Java 25, JavaFX 25, MySQL 8, JDBC with HikariCP, Maven, jBCrypt, OpenPDF.
- Room-level pessimistic locking plus a `room_nights` unique backstop for booking conflicts.
- Money as `BigDecimal` and `DECIMAL(12,2)`.
- Role checks in both UI and service layers.
- Custom exceptions: the five from the brief plus `InvalidRoomStatusTransitionException`, `AuthorizationException` and `ValidationException`.
- Scope: all 11 modules are planned; restaurant, staff and inventory are the first to be trimmed if time runs out.
- Payments are recorded, not processed through a gateway.

**Next step:** Phase 2 (UML diagrams and ADRs) after your approval.
