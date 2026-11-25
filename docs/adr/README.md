# Architecture Decision Records

Written for: OOP Lab evaluators and team members.

Each ADR records one EP2 engineering trade-off: the context, the decision, its consequences, and the alternatives considered.

| ADR | Title | EP2 trade-off |
|-----|-------|---------------|
| [0001](0001-ui-responsiveness-with-background-tasks.md) | Keep the UI responsive with background Tasks | Performance vs. UI responsiveness |
| [0002](0002-booking-consistency-with-row-locks.md) | Prevent double booking with row locks and a room-night unique key | Database consistency vs. concurrent bookings |
| [0003](0003-layered-architecture-with-selective-interfaces.md) | Layered MVC with interfaces only where needed | Modularity vs. architectural complexity |
| [0004](0004-security-vs-convenience.md) | Strong authentication and session controls | Security vs. convenience |
| [0005](0005-performance-vs-data-normalization.md) | Normalized data with stored aggregates | Normalization vs. query performance |
| [0006](0006-reusability-vs-implementation-complexity.md) | Reuse components where screens are alike | Reusability vs. complexity |

Status values: Proposed, Accepted, Superseded. Changing a decision means writing a new ADR and marking the old one Superseded, not editing history.
