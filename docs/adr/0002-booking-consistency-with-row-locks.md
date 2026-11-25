# ADR-0002: Prevent double booking with row locks and a room-night unique key

- **Status:** Accepted
- **EP2 trade-off:** Database consistency vs. concurrent booking requests

## Context

Two receptionists can search the same dates and submit bookings at the same time. A naive "check, then insert" sequence lets both succeed. This is a race condition, and it is the most serious correctness risk in the system.

Options in MySQL 8 (InnoDB):

- MySQL has no exclusion constraint for date ranges, so overlap cannot be enforced by a single table constraint.
- InnoDB supports `SELECT ... FOR UPDATE` row locks inside a transaction.
- A unique key on `(room_id, stay_date)` in a `room_nights` table can enforce "one guest per room per night" directly, since overlap of two stays reduces to a shared night.

## Decision

Use both mechanisms:

1. **Primary control (pessimistic locking):** In one transaction, lock the requested room rows with `SELECT id FROM rooms WHERE id IN (...) ORDER BY id FOR UPDATE`, re-check overlap, then insert reservation rows and `room_nights` rows.
   - Rooms are locked in ascending id order to avoid deadlocks.
2. **Backstop (unique key):** `room_nights` has `UNIQUE (room_id, stay_date)`. Any code path that skips the lock still cannot double-book.
3. **Error mapping:** a unique-key violation (`SQLState 23000`, error 1062) inside the booking transaction becomes `RoomNotAvailableException`.

Overlap checks use half-open intervals: a stay from 10 to 12 March covers the nights of 10 and 11 March, and check-out on 12 March does not conflict with a new arrival on 12 March.

## Consequences

- Positive: exactly one of two concurrent bookings succeeds (tested in [Phase 12](../phase1/Phase1_Requirements_and_Planning.md#13-system-design-plan-ep3-mapping)).
- Positive: the database enforces the rule even if application code changes.
- Negative: a second booking waits on the lock. At hotel scale this is milliseconds.
- Negative: `room_nights` adds one row per room-night, so a 365-night stay means 365 rows. Acceptable at this scale; the index on `(room_id, stay_date)` keeps lookups fast.
- Negative: deadlock is still possible if locks are taken in a different order somewhere else, so the ordering rule must be followed everywhere.

## Alternatives considered

- **Optimistic locking with a version column on `rooms`:** works, but a losing transaction must retry, and the user sees a failure more often under load. Rejected as the primary control.
- **Application-level check only:** race condition remains. Rejected.
- **Serializable isolation for the whole booking transaction:** correct, but InnoDB's serializable mode takes broader locks and hurts throughput. Rejected in favour of targeted row locks.
- **Switch to PostgreSQL with an exclusion constraint:** strongest guarantee, but the lab requires MySQL. Rejected.

## Related

- [Sequence diagram 3.3 (conflict prevention)](../uml/03-sequence-diagrams.md#33-reservation-creation-and-booking-conflict-prevention)
- [ADR-0006](0006-normalization-and-denormalized-totals.md) for the denormalized totals that are updated in the same transaction.
