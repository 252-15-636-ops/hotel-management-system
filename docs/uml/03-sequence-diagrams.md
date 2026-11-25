# 3. Sequence Diagrams

Written for: OOP Lab evaluators. Four diagrams: login, room search, reservation with conflict prevention, and check-out with payment.

## 3.1 Login with lockout

```mermaid
sequenceDiagram
    actor U as User
    participant V as LoginController (FX)
    participant BG as AuthTask (Background thread)
    participant AS as AuthService
    participant UR as UserRepository
    participant H as PasswordHasher (BCrypt)
    participant AU as AuditService

    U->>V: Enter username and password, click Login
    V->>BG: start AuthTask
    activate BG
    BG->>AS: login(username, password)
    AS->>UR: findByUsername(username)
    UR-->>AS: User (or empty)
    alt user not found or inactive
        AS-->>BG: throw AuthenticationException
    else user locked (failedAttempts >= 5 and lock not expired)
        AS-->>BG: throw AuthenticationException("Account locked")
    else password matches
        AS->>H: checkpw(password, hash)
        H-->>AS: true
        AS->>UR: resetFailedAttempts(userId)
        AS->>AU: record(LOGIN_SUCCESS)
        AS-->>BG: Session
    else password does not match
        AS->>H: checkpw(password, hash)
        H-->>AS: false
        AS->>UR: incrementFailedAttempts(userId)
        AS->>AU: record(LOGIN_FAILED)
        AS-->>BG: throw AuthenticationException
    end
    deactivate BG
    BG-->>V: onSucceeded / onFailed (FX thread via Platform.runLater)
    V-->>U: Open main window or show error message
```

## 3.2 Room search

```mermaid
sequenceDiagram
    actor R as Receptionist
    participant V as ReservationController (FX)
    participant SVC as Service (Search Task)
    participant RS as RoomService
    participant AZ as AuthorizationService
    participant RR as RoomRepository (JDBC)
    participant DB as MySQL

    R->>V: Choose dates, type, capacity; click Search
    V->>SVC: start Search Task (disable button, show progress)
    SVC->>RS: searchAvailable(criteria)
    RS->>AZ: require(session, ROOM_VIEW)
    AZ-->>RS: ok (or AuthorizationException)
    RS->>RR: findAvailable(DateRange, RoomType, capacity)
    RR->>DB: SELECT r.* FROM rooms r WHERE r.status <> 'MAINTENANCE' AND r.capacity >= ? AND NOT EXISTS (SELECT 1 FROM room_nights n WHERE n.room_id = r.id AND n.stay_date >= ? AND n.stay_date < ?)
    DB-->>RR: result set
    RR-->>RS: List of Room
    RS-->>SVC: List of Room
    SVC-->>V: onSucceeded (FX thread)
    V-->>R: Fill results table, re-enable button
```

## 3.3 Reservation creation and booking conflict prevention

This is the key concurrency diagram. Two receptionists submit overlapping bookings for the same room.

```mermaid
sequenceDiagram
    actor R1 as Receptionist A
    actor R2 as Receptionist B
    participant C1 as Controller A
    participant C2 as Controller B
    participant RS as ReservationService
    participant TX1 as Transaction A
    participant TX2 as Transaction B
    participant DB as MySQL (InnoDB)

    R1->>C1: Confirm booking Room 201, 10-12 Mar
    R2->>C2: Confirm booking Room 201, 11-13 Mar
    par Thread A
        C1->>RS: createReservation(req)
        RS->>TX1: begin
        TX1->>DB: SELECT id FROM rooms WHERE id IN (201) FOR UPDATE
        DB-->>TX1: row locked (A holds lock)
        TX1->>DB: SELECT COUNT(*) FROM room_nights WHERE room_id=201 AND stay_date IN (10,11)
        DB-->>TX1: 0
        TX1->>DB: INSERT reservations, reservation_rooms
        TX1->>DB: INSERT room_nights (201, 10 Mar), (201, 11 Mar)
        TX1->>DB: COMMIT
        DB-->>TX1: committed (lock released)
        RS-->>C1: Reservation CONFIRMED
    and Thread B
        C2->>RS: createReservation(req)
        RS->>TX2: begin
        TX2->>DB: SELECT id FROM rooms WHERE id IN (201) FOR UPDATE
        DB-->>TX2: waits for lock held by A
        DB-->>TX2: lock acquired after A commits
        TX2->>DB: SELECT COUNT(*) FROM room_nights WHERE room_id=201 AND stay_date IN (11,12)
        DB-->>TX2: 1 (11 Mar already booked by A)
        TX2->>TX2: rollback
        RS-->>C2: throw RoomNotAvailableException
    end
    C2-->>R2: "Room 201 is not available for the selected dates" and refresh search
```

Backstop: if any code path ever inserted into `room_nights` without the lock, the unique key `(room_id, stay_date)` would reject the duplicate row and the transaction would roll back.

## 3.4 Check-out with invoice and payment

```mermaid
sequenceDiagram
    actor Rec as Receptionist
    participant V as CheckOutController (FX)
    participant CO as CheckOutService
    participant BS as BillingService
    participant PS as PaymentService
    participant PF as PaymentFactory
    participant P as Payment (CashPayment, CardPayment, ...)
    participant RR as RoomRepository
    participant TM as TransactionManager
    participant DB as MySQL

    Rec->>V: Open reservation, click Check out
    V->>CO: checkOut(reservationId) [Background Task]
    CO->>TM: execute(work)
    TM->>DB: BEGIN
    CO->>BS: createInvoice(reservationId)
    BS->>DB: INSERT invoices, invoice_items (room nights)
    BS->>DB: SELECT restaurant orders not yet posted
    BS->>DB: INSERT invoice_items (restaurant)
    BS-->>CO: Invoice with subtotal, tax, discount, total
    CO->>RR: changeStatus(room, CLEANING)
    RR->>DB: UPDATE rooms SET status='CLEANING' WHERE id=? AND status='OCCUPIED'
    CO->>DB: UPDATE reservations SET status='CHECKED_OUT'
    CO->>TM: commit
    TM->>DB: COMMIT
    CO-->>V: Invoice (balance due)
    Rec->>V: Record payment of amount and method
    V->>PS: recordPayment(invoiceId, payment)
    PS->>PF: create(method, details)
    PF-->>PS: Payment (CashPayment or CardPayment or ...)
    PS->>P: process()
    P-->>PS: processed (polymorphic call)
    PS->>TM: execute(work)
    TM->>DB: BEGIN
    PS->>DB: SELECT ... FROM invoices WHERE id=? FOR UPDATE
    alt amount > balance due
        PS-->>V: throw PaymentFailedException("Amount exceeds balance")
        TM->>DB: ROLLBACK
    else valid amount
        PS->>DB: INSERT payments
        PS->>DB: UPDATE invoices SET paid_amount=paid_amount+?, balance_due=balance_due-?, status = PAID or PARTIAL
        TM->>DB: COMMIT
        PS-->>V: Payment recorded
    end
    V-->>Rec: Show receipt and success notification
```

## 3.5 Design notes

- Every service method that touches more than one table opens a transaction through `TransactionManager`, so partial writes cannot persist.
- `PaymentFactory` creates a subtype from the chosen method. Once created, `PaymentService` calls `process()` on the `Payment` reference only (polymorphism).
- UI handlers never call repositories. They call service methods through a `Task` or `Service`, and update JavaFX properties only in the `onSucceeded` or `onFailed` handler.
