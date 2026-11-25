# Phase 12 - Testing and Performance Evaluation

Written for: OOP Lab evaluators.

**Run:** `mvn -B test` on Windows 11, JDK 21.0.13, MySQL 8.4.0 on localhost, with the demo database loaded from `database/01` to `03`.

**Result:** 73 tests, 0 failures, 0 errors, 0 skipped. BUILD SUCCESS. (Four database error-handling tests were added after the first run.)

| Test class | Type | Tests | Result |
|------------|------|------:|--------|
| `DatabaseConfigTest` | Unit | 7 | Pass |
| `ModelRulesTest` | Unit (domain rules, inheritance, exceptions) | 34 | Pass |
| `PasswordHasherTest` | Unit (security) | 5 | Pass |
| `ConnectionManagerDbTest` | Database (connection, schema) | 2 | Pass |
| `AuthServiceDbTest` | Integration (sign-in, lockout, roles) | 8 | Pass |
| `BookingConcurrencyDbTest` | Concurrency (booking conflict) | 2 | Pass |
| `WorkflowDbTest` | End-to-end workflow (GUI workflow in service form) | 6 | Pass |
| `PerformanceEvaluationDbTest` | Performance measurement | 5 | Pass |

## Test cases

Format: Test ID, scenario, input, expected output, actual output, status.

### Unit tests: money, dates and rooms

| Test ID | Scenario | Input | Expected | Actual | Status |
|---------|----------|-------|----------|--------|--------|
| UT-01 | Money rounds HALF_UP to 2 dp | `10.005` | `10.01` | `10.01` | Pass |
| UT-02 | Percentage calculation is exact | `10400` x 10% | `1040.00` | `1040.00` | Pass |
| UT-03 | Date range rejects check-out not after check-in | same day | ValidationException | ValidationException | Pass |
| UT-04 | Stays that touch on one day do not overlap | 10-12 Mar, 12-14 Mar | no overlap | no overlap | Pass |
| UT-05 | Room follows the allowed status path | AVAILABLE, RESERVED, OCCUPIED, CLEANING, AVAILABLE | each step accepted | accepted | Pass |
| UT-06 | Illegal room transition is refused | AVAILABLE to CLEANING | InvalidRoomStatusTransitionException, status unchanged | as expected | Pass |
| UT-07 | Room number must be 3 or 4 digits | `A1` | ValidationException | ValidationException | Pass |
| UT-08 | Each category builds its own subclass | all 6 categories | `getCategory()` matches | matches | Pass |

### Unit tests: payments and invoices (polymorphism and exception handling)

| Test ID | Scenario | Input | Expected | Actual | Status |
|---------|----------|-------|----------|--------|--------|
| UT-09 | Cash needs no reference | amount 100, no reference | accepted | accepted | Pass |
| UT-10 | Card refuses a full card number | 16-digit number | PaymentFailedException | PaymentFailedException | Pass |
| UT-11 | Card accepts last four digits | `1111` | accepted | accepted | Pass |
| UT-12 | Bank transfer needs a bank reference | `AB` | PaymentFailedException | PaymentFailedException | Pass |
| UT-13 | Mobile payment needs a provider ID | `bad id!` | PaymentFailedException | PaymentFailedException | Pass |
| UT-14 | Factory returns the matching subclass | MOBILE_FINANCIAL | `MobilePayment` | `MobilePayment` | Pass |
| UT-15 | Invoice totals: discount before tax | 2 x 14000, discount 2800 | subtotal 28000, tax 2520, total 27720 | as expected | Pass |
| UT-16 | Payment cannot exceed balance | balance 500, pay 501 | PaymentFailedException | PaymentFailedException | Pass |
| UT-17 | Invoice status follows payments | pay 200 then 300 | PARTIALLY_PAID then PAID | as expected | Pass |
| UT-18 | Refund cannot exceed amount paid | paid 100, refund 101 | PaymentFailedException | PaymentFailedException | Pass |

### Unit tests: reservations, inventory, users and security

| Test ID | Scenario | Input | Expected | Actual | Status |
|---------|----------|-------|----------|--------|--------|
| UT-19 | Percent discount capped at room charge | 10% of 7000 | 700 | 700 | Pass |
| UT-20 | Fixed discount never exceeds charge | 9000 off 3500 | 3500 | 3500 | Pass |
| UT-21 | Cancelled booking cannot check in | CANCELLED to CHECKED_IN | InvalidReservationException | InvalidReservationException | Pass |
| UT-22 | Dates locked after check-in | change dates when CHECKED_IN | InvalidReservationException | InvalidReservationException | Pass |
| UT-23 | Stock cannot go negative | issue 6 of 5 | InsufficientStockException | InsufficientStockException | Pass |
| UT-24 | Role subclasses differ in behaviour (polymorphism) | Administrator vs Housekeeping | different dashboard titles | different | Pass |
| UT-25 | Five failed logins lock the account | 5 failures | locked for 15 minutes | locked, unlocked after 15 | Pass |
| UT-26 | Successful login clears the lock | login after failure | not locked | not locked | Pass |
| UT-27 | Password stored only as BCrypt hash | plain text | IllegalArgumentException | IllegalArgumentException | Pass |
| UT-28 | BCrypt hashes differ per salt; correct password matches | same password twice | different hashes, match | as expected | Pass |
| UT-29 | Password policy | `abc1`, `onlyletters`, `12345678` | all rejected | all rejected | Pass |

### Database tests

| Test ID | Scenario | Input | Expected | Actual | Status |
|---------|----------|-------|----------|--------|--------|
| DB-01 | Pool connects to the hotel database | `SELECT DATABASE()` | `hotel_management` | `hotel_management` | Pass |
| DB-02 | Sample data loaded | count rooms | 32 | 32 | Pass |
| DB-03 | Schema verification V-01 to V-10 (Phase 3) | see `database/04_verify.sql` | all clean | all clean | Pass |
| DB-04 | Audit table rejects UPDATE and DELETE | `UPDATE audit_logs ...` | error 1644 | error 1644 | Pass |
| DB-05 | Duplicate room-night rejected by primary key | insert existing night | error 1062 | error 1062 | Pass |
| DB-06 | Negative stock rejected by CHECK | quantity -1 | error 3819 | error 3819 | Pass |
| DB-07 | Check-in without verified ID rejected by CHECK | `id_verified = 0` | error 3819 | error 3819 | Pass |

### Integration and workflow tests

| Test ID | Scenario | Input | Expected | Actual | Status |
|---------|----------|-------|----------|--------|--------|
| IT-01 | Demo receptionist signs in | `reception` / demo password | session with RECEPTIONIST role | as expected | Pass |
| IT-02 | Wrong password refused without revealing the username | bad password | "Invalid username or password" | same | Pass |
| IT-03 | Unknown username gets the same message | `nobody-here` | same message | same | Pass |
| IT-04 | Account locks after 5 failures; correct password still refused | 5 bad, then good | "Account is locked..." | as expected | Pass |
| IT-05 | Administrator unlocks; user signs in | unlock, then sign in | signed in | signed in | Pass |
| IT-06 | Receptionist cannot open administration | `users.list()`, `audit.recent()` | AuthorizationException | AuthorizationException | Pass |
| IT-07 | Salary hidden from manager, visible to administrator | `employees()` | null for manager, values for admin | as expected | Pass |
| IT-08 | Housekeeping cannot list staff | `employees()` | AuthorizationException | AuthorizationException | Pass |
| WF-01 | Receptionist books, guest is checked in | 2 nights, room 402, passport on file | CONFIRMED then CHECKED_IN, room OCCUPIED | as expected | Pass |
| WF-02 | Restaurant posts two biryani to the room bill | 2 x 650 | subtotal 1300; second post refused | as expected | Pass |
| WF-03 | Check-out builds the bill | 2 nights x 30000 + 1300 | subtotal 61300, tax 6130, total 67430; room CLEANING | as expected | Pass |
| WF-04 | Card payment, partial refund, cash settles | 20000 card; refund 5000; cash 52430 | 47430 then 52430 then 0, status PAID | as expected | Pass |
| WF-05 | Receptionist cannot refund | refund call | AuthorizationException | AuthorizationException | Pass |
| WF-06 | Refund needs a reason | blank reason | ValidationException | ValidationException | Pass |

### Concurrency tests (NFR-05, ADR-0002)

| Test ID | Scenario | Input | Expected | Actual | Status |
|---------|----------|-------|----------|--------|--------|
| CC-01 | 20 threads book the same room and nights, three rounds | 20 simultaneous requests x 3 | 1 success, 19 refused, 0 other errors, 2 nights held | as expected in every round | Pass |
| CC-02 | Overlap refused, turnover allowed (sequential) | overlap, then same-day turnover | refused, then accepted; 5 nights held | as expected | Pass |

### Exception handling tests

Custom exceptions covered by at least one automated test: `RoomNotAvailableException` (CC-01), `InvalidReservationException` (UT-21, UT-22), `PaymentFailedException` (UT-10, UT-16, WF-04), `AuthenticationException` (IT-02, IT-04), `AuthorizationException` (IT-06, WF-05), `InvalidRoomStatusTransitionException` (UT-06), `InsufficientStockException` (UT-23), `ValidationException` (UT-07, WF-06).

`DatabaseOperationException` is covered by `DatabaseOperationTest`: SQL error codes map to plain messages, internal SQL text is not shown, and a failed transaction is rolled back.

## Performance evaluation

Measured in the same run. Times are wall-clock per operation, including the database round trip, on a laptop running MySQL locally. They are a baseline for comparison, not a benchmark of server hardware.

| Operation | Runs | Mean | p95 | Max |
|-----------|-----:|-----:|----:|----:|
| Room search (free rooms, 2-night stay) | 100 | 1.9 ms | 3.3 ms | 4.4 ms |
| Reservation creation (lock, check, write) | 40 | 15.3 ms | 21.1 ms | 33.6 ms |
| Payment processing (validate, post, balance) | 200 | 6.3 ms | 11.0 ms | 15.3 ms |
| Dashboard load (9 KPIs, 2 charts, 2 lists) | 20 | 7.2 ms | 10.5 ms | 13.7 ms |

Conflict prevention under load:

| Round | Simultaneous bookings | Accepted | Refused | Time to resolve all |
|------:|----------------------:|---------:|--------:|--------------------:|
| 1 | 50 | 1 | 49 | 124 ms |
| 2 | 50 | 1 | 49 | 87 ms |
| 3 | 50 | 1 | 49 | 88 ms |

NFR-01 (search under 500 ms) and NFR-02 (dashboard under 2 s) are met with a wide margin on this machine.

## What this evaluation does not cover

- **GUI automation:** the JavaFX screens were launched and checked for start-up errors, but no automated click tests were written. The workflow test covers the same steps at the service layer. Manual screen testing is the remaining gap.
- **Load beyond one hotel:** the performance figures are for 32 rooms and a few thousand rows. They do not show behaviour at 10,000 reservations (NFR-01 target) because the demo data is not that large.
- **Network database:** all tests ran against `localhost`. Latency over a LAN is not measured.
