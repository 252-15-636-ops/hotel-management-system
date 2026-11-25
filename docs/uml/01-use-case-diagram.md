# 1. Use Case Diagram

Written for: OOP Lab evaluators and team members.

Notation: Mermaid flowchart. Actors on the left, use cases inside the system boundary. Arrows show which actor performs which use case. Include relationships are shown with a dotted arrow labelled `<<include>>`.

```mermaid
flowchart LR
    Admin(["Administrator"])
    Manager(["Manager"])
    Recep(["Receptionist"])
    Acct(["Accountant"])
    House(["Housekeeping Staff"])
    Rest(["Restaurant Staff"])

    subgraph HMS["Hotel Management System"]
        UC1(["UC-01 Log in"])
        UC2(["UC-02 Manage users and roles"])
        UC3(["UC-03 Manage rooms"])
        UC4(["UC-04 Manage guests"])
        UC5(["UC-05 Search available rooms"])
        UC6(["UC-06 Create reservation"])
        UC7(["UC-07 Modify or cancel reservation"])
        UC8(["UC-08 Check in guest"])
        UC9(["UC-09 Check out guest"])
        UC10(["UC-10 Generate invoice"])
        UC11(["UC-11 Record payment"])
        UC12(["UC-12 Process refund"])
        UC13(["UC-13 Manage housekeeping tasks"])
        UC14(["UC-14 Report maintenance issue"])
        UC15(["UC-15 Manage menu and orders"])
        UC16(["UC-16 Add restaurant charge to bill"])
        UC17(["UC-17 Manage employees, attendance, leave"])
        UC18(["UC-18 Manage inventory"])
        UC19(["UC-19 View dashboard"])
        UC20(["UC-20 Generate and export reports"])
        UC21(["UC-21 View audit log"])
    end

    Admin --> UC1
    Admin --> UC2
    Admin --> UC3
    Admin --> UC20
    Admin --> UC21
    Manager --> UC1
    Manager --> UC3
    Manager --> UC17
    Manager --> UC19
    Manager --> UC20
    Recep --> UC1
    Recep --> UC4
    Recep --> UC5
    Recep --> UC6
    Recep --> UC7
    Recep --> UC8
    Recep --> UC9
    Recep --> UC10
    Recep --> UC11
    Acct --> UC1
    Acct --> UC10
    Acct --> UC11
    Acct --> UC12
    Acct --> UC20
    House --> UC1
    House --> UC13
    House --> UC14
    Rest --> UC1
    Rest --> UC15
    Rest --> UC16
    Rest --> UC18

    UC6 -. "include" .-> UC5
    UC8 -. "include" .-> UC1
    UC9 -. "include" .-> UC10
    UC9 -. "include" .-> UC11
    UC16 -. "extend" .-> UC10
    UC7 -. "extend" .-> UC5
```

## Use case descriptions (summary)

| ID | Use case | Primary actor | Brief description |
|----|----------|---------------|-------------------|
| UC-01 | Log in | All users | Authenticate with username and password. Lockout after 5 failures. |
| UC-02 | Manage users and roles | Administrator | Create, deactivate, reset users; assign roles. |
| UC-03 | Manage rooms | Administrator, Manager | Create, update, deactivate rooms; change status within allowed transitions. |
| UC-04 | Manage guests | Receptionist | Register and edit guest profiles. |
| UC-05 | Search available rooms | Receptionist | Find rooms by date range, type, capacity. |
| UC-06 | Create reservation | Receptionist | Book rooms with dates, discount, special requests. Includes UC-05. |
| UC-07 | Modify or cancel reservation | Receptionist | Change dates or rooms, or cancel. Extends UC-05 when rooms change. |
| UC-08 | Check in guest | Receptionist | Verify reservation and ID, assign room, mark occupied. |
| UC-09 | Check out guest | Receptionist | Build final bill, take payment, release room to Cleaning. Includes UC-10 and UC-11. |
| UC-10 | Generate invoice | Receptionist, Accountant | Create or update invoice with all charges, tax, discounts. |
| UC-11 | Record payment | Receptionist, Accountant | Record full or partial payment with method and reference. |
| UC-12 | Process refund | Accountant | Refund against a payment, with reason. |
| UC-13 | Manage housekeeping tasks | Housekeeping Staff, Manager | Create, assign, and complete cleaning tasks. |
| UC-14 | Report maintenance issue | Housekeeping Staff | Raise a maintenance request with priority. |
| UC-15 | Manage menu and orders | Restaurant Staff | Maintain menu; place and track orders. |
| UC-16 | Add restaurant charge to bill | Restaurant Staff | Post a completed room order to the guest's open invoice. Extends UC-10. |
| UC-17 | Manage employees, attendance, leave | Manager | Staff profiles, attendance, leave approvals, performance. |
| UC-18 | Manage inventory | Restaurant Staff, Manager | Stock in and out, suppliers, low-stock alerts. |
| UC-19 | View dashboard | Manager, Administrator | Live occupancy, revenue, check-ins and check-outs. |
| UC-20 | Generate and export reports | Administrator, Manager, Accountant | Revenue, occupancy, payments, attendance, inventory; PDF and CSV. |
| UC-21 | View audit log | Administrator, Manager, Accountant | Read-only log of sensitive actions. |

Permission detail for each use case is in [Phase 1 section 7](../phase1/Phase1_Requirements_and_Planning.md#7-user-roles-and-permissions-matrix).
