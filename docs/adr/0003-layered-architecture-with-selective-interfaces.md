# ADR-0003: Layered MVC architecture with interfaces only where a second implementation is realistic

- **Status:** Accepted
- **EP2 trade-off:** Code modularity vs. architectural complexity

## Context

The brief asks for a clean, modular, maintainable architecture with MVC and clear separation of UI, business logic and database access. Taken to the extreme, a full hexagonal or ports-and-adapters design gives an interface and an adapter for every class. That multiplies files and makes a student project harder to read and defend.

## Decision

- Use layered packages: `controller` (JavaFX), `service`, `repository` and `dao`, `model`, plus cross-cutting `security`, `exception`, `validation`, `config`, `util`, `thread`, `report` (the package list in the brief).
- Declare interfaces only where there is a real reason for a second implementation:
  - **Repositories** (for in-memory test fakes, NFR-12).
  - **Payments** (`Payable`, with four implementations).
  - **Reports** (`Reportable`, with five generators).
  - **Pricing** (`PricingStrategy`, with three strategies).
  - **Notifications** (`Notifiable`).
  - **Authentication** (`Authenticatable`, implemented by `User`).
- Do not create interfaces for services, controllers, or simple value objects. Services are concrete classes.
- Controllers call services. Services call repositories. Nothing calls upward.

## Consequences

- Positive: a reader can follow one request from FXML to SQL in a few files.
- Positive: interfaces are where the OOP requirements are demonstrated (polymorphism, abstraction).
- Negative: some services are concrete and cannot be swapped without editing their callers. Accepted, since no second implementation is planned.
- Negative: a reviewer might ask why `ReservationService` is not an interface. The answer is this ADR.

## Alternatives considered

- **Full ports-and-adapters with an interface per class:** maximum flexibility, too much ceremony for one hotel. Rejected.
- **Single-layer code in controllers:** simplest, violates NFR-09 and makes testing impossible. Rejected.
- **A framework such as Spring:** handles wiring and transactions, but it adds a large dependency and is not part of the OOP lab's learning objectives. Rejected; wiring is manual through constructors.

## Related

- [Architecture diagram](../uml/05-system-architecture.md)
- [Class diagram section 2.4](../uml/02-class-diagram.md#24-service-and-repository-layers)
