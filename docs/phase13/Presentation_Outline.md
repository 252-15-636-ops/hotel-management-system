# Presentation Outline - Hotel Management System

Written for: the OOP Lab evaluator. About 15 minutes, with a 5-minute live demo.

| # | Slide or segment | Time | What to say | What to show |
|--:|------------------|-----:|-------------|--------------|
| 1 | Title | 0:30 | Project name, team, course | Title slide |
| 2 | The problem | 1:00 | Double bookings, missed charges, no live view | One sketch of the old spreadsheet workflow |
| 3 | Scope and roles | 1:00 | Six roles, eleven modules, what is out of scope | Permissions table from Phase 1 |
| 4 | Architecture | 1:30 | MVC, service layer, repositories, why | Architecture diagram ([05](../uml/05-system-architecture.md)) |
| 5 | Database | 1:00 | 38 tables, money as DECIMAL, double-booking key, audit triggers | ERD or the `room_nights` primary key |
| 6 | OOP: inheritance and polymorphism | 1:30 | `User` and `Payment` hierarchies; `process()` template | Class diagram ([02](../uml/02-class-diagram.md)), section 2.2 |
| 7 | OOP: interfaces, exceptions, encapsulation | 1:00 | `Payable`, `Searchable`, custom exceptions, `Invoice.applyPayment` guard | Code: `Invoice.applyPayment` |
| 8 | Engineering trade-offs (EP2) | 1:30 | Two of the six ADRs in depth: locks vs. consistency, UI vs. background work | [ADR-0002](../adr/0002-booking-consistency-with-row-locks.md) and [ADR-0001](../adr/0001-ui-responsiveness-with-background-tasks.md) |
| 9 | Concurrency | 1:00 | 20 simultaneous bookings, exactly one wins | Terminal: `mvn -Dtest=BookingConcurrencyDbTest test` |
| 10 | Multithreading in the UI | 0:45 | Background `Task`, results on the FX thread | `TaskRunner` in `thread/` |
| 11 | Live demo | 5:00 | See the script below | Running application |
| 12 | Testing | 0:45 | 69 tests, unit, database, concurrency, workflow | Test report summary ([Phase 12](../phase12/Phase12_Test_Report.md)) |
| 13 | Performance | 0:45 | Search 1.9 ms, booking 15 ms, dashboard 7 ms | Performance table |
| 14 | Limitations and future work | 0:45 | Payments not processed, no GUI tests, placeholder currency | Limitations list ([report section 18](Project_Report.md#18-limitations)) |
| 15 | Questions | - | - | Repository link |

## Live demo script (5 minutes)

1. Sign in as `reception` / `Reception@123`. Show the sidebar: fewer items than the administrator's.
2. **Dashboard:** point to occupied rooms, today's check-ins, the monthly chart.
3. **Reservations:** arrival 3 days from now, departure 5 days from now, find rooms, book a room with a 10% discount.
4. **Restaurant** (sign out, sign in as `restaurant` / `Restaurant@123`): place an order for an occupied room, advance it to served, post it to the bill.
5. **Check-out** as `reception`: show the bill with the restaurant charge and tax.
6. **Billing** as `accounts` / `Accounts@123`: record a partial card payment, then refund part of it with a reason. Show that the refund needs a reason.
7. **Administration** as `admin` / `Admin@123`: show the audit log with the sign-in and the payment.

If time is short, skip step 3 and show the terminal run of the concurrency test instead.

## Questions to be ready for

- *Why not Spring or Hibernate?* The lab is about OOP and JDBC. Manual wiring keeps every dependency visible (ADR-0003).
- *How do you stop two people booking the same room?* A locked transaction on the room, a locking read on the nights, and a primary key on room-nights as the backstop (ADR-0002).
- *Why are passwords safe?* BCrypt at cost 12. The model refuses plain text. Failed logins lock the account (ADR-0004).
- *What happens when the database goes down?* The start-up screen says so; each operation shows a plain message and rolls back.
- *What would you change first?* Convert the screens to FXML and add GUI tests (section 19).
