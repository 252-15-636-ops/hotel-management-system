# ADR-0001: Keep the UI responsive by running slow operations in background Tasks

- **Status:** Accepted
- **EP2 trade-off:** Application performance vs. UI responsiveness

## Context

Database calls for reports, dashboard summaries and room searches can exceed 200 ms, and reports can take seconds. JavaFX runs all scene-graph work on one Application Thread. A blocking call there freezes the window.

Running every call on a background thread would add overhead and complexity for trivial lookups, such as loading a dropdown of 6 room types.

## Decision

- Any operation expected to exceed 200 ms runs in a JavaFX `Task` or `Service` through `thread.TaskRunner`. This covers login, room search, dashboard loading, report generation and export.
- Small lookups (reference data, one-row reads) stay synchronous.
- Dashboard queries run in parallel, one `Task` per widget group.
- Results are applied only in `onSucceeded` or `onFailed`, which JavaFX runs on the FX thread.
- No code writes to a `Node` or `Property` from a non-FX thread. `FxThreadGuard` checks this in tests.

## Consequences

- Positive: the window stays responsive during slow queries. Dashboard and reports are visibly progressive.
- Positive: a single rule governs threading, so reviewers can check it.
- Negative: more code paths (`Task` setup, loading indicators, error handling).
- Negative: race conditions are possible if two tasks update the same view, so each view keeps one active task and cancels the previous one on a new request.

## Alternatives considered

- **Everything synchronous:** simple, but freezes the UI on slow queries. Rejected.
- **Everything asynchronous:** consistent, but adds overhead and code noise for trivial reads. Rejected.
- **Virtual threads for all DB calls:** attractive on Java 25, but JavaFX still requires FX-thread updates, so it does not remove the need for `Task`. Rejected for the UI layer, possible later for batch jobs.

## Related

- [Sequence diagram 3.2 (room search)](../uml/03-sequence-diagrams.md#32-room-search)
- [Architecture threading boundary](../uml/05-system-architecture.md#threading-boundary)
- [ADR-0002](0002-booking-consistency-with-row-locks.md)
