# 2. Class Diagram

Written for: OOP Lab evaluators. Shows the domain model, the inheritance and interface hierarchies that demonstrate EP1, and the service and repository layers.

Only key attributes and methods are shown. Getters, setters and private helpers are omitted for readability.

## 2.1 Interfaces and value objects

```mermaid
classDiagram
    direction LR

    class Authenticatable {
        <<interface>>
        +authenticate(password) boolean
        +getRole() Role
    }
    class Payable {
        <<interface>>
        +getAmount() Money
        +process() void
    }
    class Searchable~T~ {
        <<interface>>
        +search(criteria) List~T~
    }
    class Reportable {
        <<interface>>
        +generate(DateRange) ReportResult
    }
    class Notifiable {
        <<interface>>
        +notifyUser(Message) void
    }

    class Money {
        <<value object>>
        -BigDecimal amount
        +add(Money) Money
        +subtract(Money) Money
        +multiply(BigDecimal) Money
        +isGreaterThan(Money) boolean
    }
    class DateRange {
        <<value object>>
        -LocalDate start
        -LocalDate end
        +overlaps(DateRange) boolean
        +nights() long
    }
```

## 2.2 Domain model and inheritance

```mermaid
classDiagram
    direction TB

    class BaseEntity {
        <<abstract>>
        #long id
        #LocalDateTime createdAt
        #LocalDateTime updatedAt
    }

    class User {
        <<abstract>>
        -String username
        -String passwordHash
        -boolean active
        -int failedAttempts
        +authenticate(password) boolean
        +getPermissions() Set~Permission~
        +getRole()* Role
    }
    class Administrator
    class Manager
    class Receptionist
    class Accountant
    class HousekeepingStaff
    class RestaurantStaff

    class Payment {
        <<abstract>>
        -Money amount
        -PaymentMethod method
        -String reference
        -LocalDateTime paidAt
        +process()* void
        +getAmount() Money
    }
    class CashPayment
    class CardPayment {
        -String maskedCardNumber
        +process() void
    }
    class BankTransferPayment {
        -String bankReference
        +process() void
    }
    class MobilePayment {
        -String mobileNumber
        +process() void
    }

    class Room {
        <<abstract>>
        -String roomNumber
        -int floor
        -RoomStatus status
        -Money basePrice
        +getNightlyRate(DateRange) Money
        +changeStatus(RoomStatus) void
    }
    class StandardRoom
    class DeluxeRoom
    class SuperDeluxeRoom
    class ExecutiveRoom
    class SuiteRoom
    class PresidentialSuite

    class PricingStrategy {
        <<interface>>
        +price(Room, DateRange) Money
    }
    class StandardPricing
    class WeekendPricing
    class LongStayDiscountPricing

    class Notifier {
        <<abstract>>
        +notifyUser(Message)* void
        #format(Message) String
    }
    class InAppNotifier
    class LogNotifier

    class ReportGenerator {
        <<abstract>>
        +generate(DateRange) ReportResult
        #collect(DateRange)* List~Object~
        #format(List~Object~)* ReportResult
        #export(ReportResult, Path) void
    }
    class RevenueReport
    class OccupancyReport
    class PaymentReport
    class AttendanceReport
    class InventoryReport

    BaseEntity <|-- User
    BaseEntity <|-- Payment
    BaseEntity <|-- Room
    BaseEntity <|-- Guest
    BaseEntity <|-- Reservation
    BaseEntity <|-- Invoice

    Authenticatable <|.. User
    User <|-- Administrator
    User <|-- Manager
    User <|-- Receptionist
    User <|-- Accountant
    User <|-- HousekeepingStaff
    User <|-- RestaurantStaff

    Payable <|.. Payment
    Payment <|-- CashPayment
    Payment <|-- CardPayment
    Payment <|-- BankTransferPayment
    Payment <|-- MobilePayment

    Room <|-- StandardRoom
    Room <|-- DeluxeRoom
    Room <|-- SuperDeluxeRoom
    Room <|-- ExecutiveRoom
    Room <|-- SuiteRoom
    Room <|-- PresidentialSuite

    PricingStrategy <|.. StandardPricing
    PricingStrategy <|.. WeekendPricing
    PricingStrategy <|.. LongStayDiscountPricing
    Room ..> PricingStrategy : uses

    Notifier <|-- InAppNotifier
    Notifier <|-- LogNotifier
    Notifiable <|.. Notifier

    ReportGenerator <|-- RevenueReport
    ReportGenerator <|-- OccupancyReport
    ReportGenerator <|-- PaymentReport
    ReportGenerator <|-- AttendanceReport
    ReportGenerator <|-- InventoryReport
    Reportable <|.. ReportGenerator
```

## 2.3 Core entities and relationships

```mermaid
classDiagram
    direction TB

    class Guest {
        -String fullName
        -String phone
        -String email
        -String nationality
        -String idNumber
        -IdType idType
    }

    class Reservation {
        -String confirmationNumber
        -DateRange stay
        -ReservationStatus status
        -Money discountAmount
        -String specialRequests
        +calculateEstimate() Money
        +confirm() void
        +cancel(String reason) void
    }

    class ReservationRoom {
        -long roomId
        -DateRange stay
        -Money nightlyRate
    }

    class RoomNight {
        -long roomId
        -LocalDate stayDate
        -long reservationId
    }

    class Invoice {
        -String invoiceNumber
        -Money subtotal
        -Money taxAmount
        -Money discountAmount
        -Money paidAmount
        -InvoiceStatus status
        +getBalanceDue() Money
        +addItem(InvoiceItem) void
        +applyPayment(Payment) void
    }

    class InvoiceItem {
        -String description
        -ChargeType type
        -int quantity
        -Money unitPrice
        +lineTotal() Money
    }

    class Refund {
        -Money amount
        -String reason
        -LocalDateTime refundedAt
    }

    class HousekeepingTask {
        -TaskStatus status
        -LocalDate scheduledDate
    }

    class MaintenanceRequest {
        -Priority priority
        -String description
        -RequestStatus status
    }

    class MenuItem {
        -String name
        -Money price
        -boolean available
    }

    class RestaurantOrder {
        -OrderStatus status
        -LocalDateTime placedAt
        +addItem(MenuItem, int) void
    }

    class Employee {
        -String fullName
        -Money monthlySalary
        -LocalDate joinedOn
    }

    class AuditLog {
        -String action
        -String entityType
        -long entityId
        -LocalDateTime createdAt
    }

    class Room {
        -String roomNumber
        -RoomStatus status
    }

    Reservation "1" *-- "1..*" ReservationRoom : contains
    ReservationRoom "*" --> "1" Room : assigned to
    Reservation "*" --> "1" Guest : booked by
    Reservation "1" --> "0..1" Invoice : billed on
    Invoice "1" *-- "0..*" InvoiceItem : contains
    Invoice "1" *-- "0..*" Payment : receives
    Payment "1" --> "0..*" Refund : refunded by
    RoomNight "*" --> "1" Room : for
    HousekeepingTask "*" --> "1" Room : cleans
    HousekeepingTask "*" --> "0..1" Employee : assigned to
    MaintenanceRequest "*" --> "1" Room : concerns
    RestaurantOrder "*" --> "0..1" Invoice : posts to
    RestaurantOrder "1" *-- "1..*" MenuItem : includes
    Employee "0..1" --> "1" User : linked to
```

## 2.4 Service and repository layers

```mermaid
classDiagram
    direction LR

    class ReservationService {
        -ReservationRepository reservations
        -RoomRepository rooms
        -RoomNightRepository roomNights
        -TransactionManager tx
        +createReservation(CreateReservationRequest) Reservation
        +modifyReservation(long id, ModifyRequest) Reservation
        +cancelReservation(long id, String reason) void
    }
    class RoomService {
        -RoomRepository rooms
        -AuthorizationService auth
        +searchAvailable(Searchable criteria) List~Room~
        +changeStatus(long roomId, RoomStatus to) void
    }
    class CheckInService {
        -ReservationRepository reservations
        -RoomRepository rooms
        +checkIn(long reservationId) void
    }
    class CheckOutService {
        -BillingService billing
        -PaymentService payments
        -RoomRepository rooms
        +checkOut(long reservationId) Invoice
    }
    class BillingService {
        -InvoiceRepository invoices
        +createInvoice(long reservationId) Invoice
        +addCharge(long invoiceId, InvoiceItem item) void
    }
    class PaymentService {
        -PaymentRepository payments
        -InvoiceRepository invoices
        +recordPayment(long invoiceId, Payment payment) void
        +refund(long paymentId, Money amount, String reason) Refund
    }
    class AuthService {
        -UserRepository users
        -PasswordHasher hasher
        +login(String username, String password) Session
    }
    class AuthorizationService {
        +require(Session s, Permission p) void
        +canAccess(Session s, Permission p) boolean
    }
    class AuditService {
        -AuditLogRepository audit
        +record(AuditEvent e) void
    }
    class DashboardService {
        -RoomRepository rooms
        -InvoiceRepository invoices
        +loadSummary(DateRange range) DashboardSummary
    }

    class RoomRepository {
        <<interface>>
        +findById(long id) Optional~Room~
        +findAvailable(DateRange, RoomType) List~Room~
        +update(Room room) void
    }
    class ReservationRepository {
        <<interface>>
        +save(Reservation r) void
        +findByConfirmation(String n) Optional~Reservation~
    }
    class JdbcRoomRepository
    class JdbcReservationRepository
    class TransactionManager {
        +execute(TxWork work) T
    }
    class ConnectionManager {
        <<singleton>>
        -HikariDataSource pool
        +getConnection() Connection
    }

    ReservationService --> RoomRepository
    ReservationService --> ReservationRepository
    ReservationService --> TransactionManager
    CheckOutService --> BillingService
    CheckOutService --> PaymentService
    RoomService --> AuthorizationService
    RoomRepository <|.. JdbcRoomRepository
    ReservationRepository <|.. JdbcReservationRepository
    JdbcRoomRepository ..> ConnectionManager
    TransactionManager ..> ConnectionManager
```

## 2.5 Design notes

- `Payment` is abstract and implements `Payable`. `PaymentService` depends on `Payment`, so adding a new method means adding a subclass, not editing the service.
- `Room` subclasses carry category-specific defaults. Pricing is delegated to `PricingStrategy`, so pricing rules can change without touching room classes.
- `User` subclasses override `getRole()` and `getPermissions()`. `AuthorizationService` calls these through the `User` reference, so permission checks are dynamically dispatched.
- Repositories are interfaces. Services receive them through constructors, which lets tests use in-memory fakes (NFR-12).
- `ConnectionManager` is the only singleton and wraps the Hikari pool.
