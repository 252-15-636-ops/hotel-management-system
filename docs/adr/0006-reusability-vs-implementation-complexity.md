# ADR-0006: Reuse shared components and abstractions where screens are similar, not where they differ

- **Status:** Accepted
- **EP2 trade-off:** Reusability vs. implementation complexity

## Context

The system has about 20 list and form screens. Many are alike: a table with search, a filter bar, and add/edit/delete buttons. Writing each from scratch duplicates code. A fully generic CRUD framework, however, is hard to read, hard to debug, and hard to explain to an evaluator.

The forms differ in fields and validation, so a generic form engine would need many special cases.

## Decision

Reuse where the screens are similar:

- **`DataTable` component:** a reusable JavaFX control with a search field, sort, filter hook, pagination and row selection. Used by every list screen.
- **`Searchable<T>` interface:** each repository or service that supports search implements it, so the table's search box can call any of them.
- **Dialogs:** `ConfirmDialog`, `ErrorDialog`, `Toast` notifications, shared across modules.
- **Validation:** a `Validator` base with rule classes (`RequiredRule`, `EmailRule`, `PhoneRule`, `RangeRule`). Forms compose rules.
- **Report template method:** `ReportGenerator` (ADR-0003) runs the same collect, format, export pipeline for all reports.

Do not reuse where the screens differ:

- Forms are written per module using FXML. There is no generic form engine.
- Services contain their own business rules. No generic CRUD service.

## Consequences

- Positive: roughly one third less UI code than writing each list from scratch (estimate, to be measured in Phase 10).
- Positive: a fix to `DataTable` improves every list at once.
- Positive: forms remain readable, and each can be explained on its own.
- Negative: `DataTable` must support the needs of the most complex list. Simple lists carry a little unused configuration.
- Negative: some duplication remains in form code. Accepted, since it reads more clearly than an abstraction.

## Alternatives considered

- **Generic CRUD framework (annotation-driven forms and tables):** maximum reuse, but the code is hard to debug and explain. Rejected.
- **Copy and paste each screen:** simplest to write, but a bug fix must be repeated in each screen. Rejected.
- **Third-party table library (for example, TableFilter or ControlsFX):** useful, but adds a dependency and hides JavaFX mechanics the lab wants students to show. ControlsFX may still be used for specific controls if needed.

## Related

- [Class diagram section 2.4](../uml/02-class-diagram.md#24-service-and-repository-layers)
- [ADR-0003](0003-layered-architecture-with-selective-interfaces.md)
