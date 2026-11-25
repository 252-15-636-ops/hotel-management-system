# 5. System Architecture Diagram

Written for: OOP Lab evaluators. Shows the layers, the packages from the Phase 1 plan, and the threading boundary.

```mermaid
flowchart TB
    subgraph Desktop["Desktop application (single JVM)"]
        direction TB

        subgraph UI["View - JavaFX"]
            FXML["FXML views"]
            CSS["CSS themes (light, dark)"]
            Comp["Reusable components: DataTable, Toast, ConfirmDialog"]
        end

        subgraph CTRL["Controller - package controller"]
            C1["Event handlers, bindings, input validation display"]
        end

        subgraph THR["Background - package thread"]
            T1["TaskRunner: wraps Task and Service"]
            T2["MaintenanceScheduler: ScheduledExecutorService"]
        end

        subgraph SVC["Service layer - package service"]
            S1["Business rules, transactions, calculations"]
            S2["AuthorizationService, AuditService"]
        end

        subgraph DAO["Repository / DAO - packages repository and dao"]
            R1["Repository interfaces"]
            R2["JDBC implementations with PreparedStatement"]
        end

        subgraph MODEL["Model - package model"]
            M1["Entities, value objects, enums"]
        end

        subgraph CROSS["Cross-cutting"]
            X1["security: BCrypt, Session"]
            X2["exception: custom exceptions"]
            X3["validation: input rules"]
            X4["config: loads db.properties"]
            X5["report: PDF and CSV exporters"]
            X6["util: Money formatting, date helpers"]
        end
    end

    subgraph DB["Database server"]
        MySQL[("MySQL 8 InnoDB\nhotel_management")]
    end

    FXML --> CTRL
    Comp --> CTRL
    CTRL -- "calls via Task / Service" --> T1
    CTRL --> S1
    T1 --> S1
    T2 --> S1
    S1 --> S2
    S1 --> R1
    S2 --> R1
    R1 --> R2
    R2 -- "JDBC, HikariCP pool" --> MySQL
    S1 -. uses .-> M1
    R2 -. maps to .-> M1
    S1 -. uses .-> X2
    X5 -. reads .-> S1
    X4 -. provides credentials .-> R2

    classDef ui fill:#DCE8F7,stroke:#2F5C8F
    classDef svc fill:#E3F2E5,stroke:#2E7D32
    classDef dao fill:#FFF1DC,stroke:#B26A00
    classDef db fill:#F3E5F5,stroke:#6A1B9A
    class UI,CTRL ui
    class SVC,THR svc
    class DAO dao
    class DB db
```

## Layer rules

| Rule | Reason |
|------|--------|
| Controllers never import `dao` or `repository` classes. | Keeps UI code free of SQL and transaction logic (NFR-09). |
| Only `repository` implementations import `java.sql`. | Confines JDBC to one layer. |
| Services depend on repository interfaces, not implementations. | Enables unit tests with fakes (NFR-12). |
| Background work is started through `thread.TaskRunner`. | Central place for threading rules (NFR-03). |
| Model classes have no dependencies on other layers. | They can be reused and tested in isolation. |
| Credentials come from `config`, not from source. | Satisfies the security requirement. |

## Threading boundary

```mermaid
flowchart LR
    FX["JavaFX Application Thread\n(UI updates only)"] -- "start Task" --> BG["Worker thread pool\n(DB and report work)"]
    BG -- "onSucceeded / onFailed\nvia Platform.runLater" --> FX
    SCH["Scheduled thread\n(maintenance check)"] -- "Platform.runLater" --> FX
```
