# ADR-0005: Third normal form for transactional data, with a small set of stored aggregates

- **Status:** Accepted
- **EP2 trade-off:** Data normalization vs. query performance

## Context

Strict normalization avoids update anomalies, but dashboards and invoice views need totals quickly: revenue for the month, outstanding balance per guest, paid amount per invoice. Computing these from line items and payments on every page load means joins and sums over growing tables.

Hotel data is moderate in volume: a few thousand reservations per year for one property. The performance pressure is mainly on the dashboard, not on writes.

## Decision

- Transactional tables are in third normal form. Guest, room, reservation, invoice and payment data are stored once and referenced by key.
- A small, named set of derived values is stored and updated in the same transaction as the change that affects them:
  - `invoices.paid_amount` and `invoices.balance_due`, updated when a payment or refund is recorded.
  - `invoices.subtotal`, `tax_amount`, `total_amount`, updated when items are added or removed.
  - `reservations.discount_amount`.
- Every stored aggregate is listed in the schema with a comment naming its source of truth, and a test reconciles it against the detail rows (Phase 12).
- Indexes on the columns used by dashboard and report filters: reservation dates and status, invoice status and guest, payment date, audit log timestamp.
- Money is `DECIMAL(12,2)`. Floating-point types are not used.

## Consequences

- Positive: dashboard totals are single-row or small-range reads.
- Positive: the reconciliation test catches drift between stored aggregates and detail rows.
- Negative: write paths are more complex, because every change to items or payments must update the aggregates in the same transaction.
- Negative: a bug in one write path can leave an aggregate wrong. The reconciliation test and the transaction boundary are the mitigations.

## Alternatives considered

- **Fully normalized, compute everything on read:** cleanest model, slower dashboard as data grows. Rejected for dashboard speed, but used for everything else.
- **Materialized views:** MySQL does not support them natively. Rejected.
- **Summary table refreshed nightly:** fast reads, but stale during the day, which confuses receptionists checking balances. Rejected.
- **Cache layer (in-memory):** adds invalidation complexity for a single desktop app. Rejected.

## Related

- [ADR-0002](0002-booking-consistency-with-row-locks.md) for the transaction boundary.
- Schema in Phase 3.
