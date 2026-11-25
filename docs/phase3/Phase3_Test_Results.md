# Phase 3 - Database Schema: Test Results

Written for: OOP Lab evaluators and team members.

**Environment:** MySQL 8.4.0 (portable zip, `utf8mb4`, InnoDB) on Windows 11, local server on `127.0.0.1:3306`.

## Scripts

| Script | Purpose | Result |
|--------|---------|--------|
| `database/01_schema.sql` | Creates 38 tables, keys, check constraints, indexes, audit triggers | Runs without errors |
| `database/02_reference_data.sql` | Roles, 29 permissions, role mapping, room types, amenities, departments, menu categories, settings | Runs without errors |
| `database/03_sample_data.sql` | 6 users, 8 employees, 32 rooms, 8 guests, 6 reservations, invoices, payments, restaurant orders, inventory, staff records | Runs without errors |
| `database/04_verify.sql` | Consistency checks V-01 to V-10 | See below |

## Row counts after load

| Table group | Rows |
|-------------|------|
| Tables created | 38 |
| Users | 6 |
| Rooms | 32 (27 available, 2 occupied, 1 reserved, 1 cleaning, 1 maintenance) |
| Reservations | 6 (2 checked in, 1 checked out, 1 confirmed, 1 confirmed with discount, 1 cancelled) |
| Room-nights held | 14 |
| Invoices | 2 (1 partially paid, 1 paid) |

## Verification checks

| ID | Check | Expected | Actual | Status |
|----|-------|----------|--------|--------|
| V-01 | Table count | 38 | 38 | Pass |
| V-02 | Room status distribution | All 5 statuses present | Present | Pass |
| V-03 | Invoice arithmetic (subtotal + tax - discount = total; total - paid = balance) | 0 rows | 0 rows | Pass |
| V-04 | Invoice paid amount equals sum of completed payments | 0 rows | 0 rows | Pass |
| V-05 | Stock on hand equals stock in minus stock out | 0 rows | 0 rows | Pass |
| V-06 | No room-night held by two stays | 0 rows | 0 rows | Pass |
| V-07 | Every room-night belongs to a reservation holding that room | 0 rows | 0 rows | Pass |
| V-08 | Cancelled reservations hold no room-nights | 0 | 0 | Pass |
| V-09 | Audit log rejects UPDATE | Error 1644 "audit_logs is append-only" | Error 1644 "audit_logs is append-only" | Pass |
| V-10 | Double-booking backstop rejects a duplicate room-night | Error 1062 duplicate key | Error 1062 Duplicate entry '2-2026-11-20' for key 'room_nights.PRIMARY' | Pass |

Additional constraint checks run during this phase:

| Test | Write attempted | Expected | Actual | Status |
|------|-----------------|----------|--------|--------|
| C-01 | Set stock on hand to -1 | Rejected | Error 3819 `ck_inv_quantity` | Pass |
| C-02 | Check in a reservation with `id_verified = 0` | Rejected | Error 3819 `ck_check_ins_verified` | Pass |

## Findings

- **Fixed during testing:** the first draft of the sample data had a wrong table count in the documentation (39 instead of 38). Corrected.
- **Open item:** the six demo users are inserted with the placeholder hash `NEEDS_HASH`. They cannot log in until the Phase 8 first-run seeder replaces the hashes with BCrypt hashes. Until then, login will fail for every demo account.
- **Open item:** the currency code `BDT` in `hotel_settings` is a placeholder. Please confirm the currency (Phase 1 open question 5).
