# 4. Activity Diagram: Check-in to Check-out

Written for: OOP Lab evaluators. Shows the decisions and parallel branches in the stay lifecycle.

```mermaid
flowchart TD
    Start([Guest arrives]) --> Find[Find reservation by confirmation number or guest name]
    Find --> Exists{Reservation found?}
    Exists -- No --> Walk[Create new reservation via booking flow]
    Walk --> Find
    Exists -- Yes --> Status{Status = CONFIRMED?}
    Status -- No --> Reject[Show error: reservation not checkable]
    Reject --> EndNo([End])
    Status -- Yes --> IdCheck{Guest ID on file?}
    IdCheck -- No --> CaptureId[Capture passport or NID]
    CaptureId --> IdCheck
    IdCheck -- Yes --> RoomCheck{Assigned room Reserved or Available?}
    RoomCheck -- No --> Reassign[Reassign to available room of same type]
    Reassign --> RoomFound{Room found?}
    RoomFound -- No --> Escalate[Notify manager: overbooking]
    Escalate --> EndNo
    RoomFound -- Yes --> RoomCheck
    RoomCheck -- Yes --> CheckIn[Record check-in time, set room OCCUPIED, reservation CHECKED_IN]
    CheckIn --> Stay([Guest stays])

    Stay --> Orders{Restaurant or room service order?}
    Orders -- Yes --> PlaceOrder[Create restaurant order]
    PlaceOrder --> Deliver[Kitchen prepares and serves]
    Deliver --> Post[Post order total to open invoice]
    Post --> Orders
    Orders -- No --> Departure{Check-out requested?}
    Departure -- No --> Stay

    Departure -- Yes --> Early{Earlier than booked check-out?}
    Early -- Yes --> Recalc[Recalculate room nights]
    Early -- No --> Build
    Recalc --> Build[Build invoice: room nights, services, restaurant]
    Build --> Discount{Discount on reservation?}
    Discount -- Yes --> ApplyDisc[Apply percentage or fixed discount]
    Discount -- No --> Tax
    ApplyDisc --> Tax[Apply tax rate from hotel settings]
    Tax --> Total[Calculate total and balance due]

    Total --> Pay{Balance due > 0?}
    Pay -- Yes --> Method[Choose payment method]
    Method --> Amount{Amount valid?}
    Amount -- No --> Method
    Amount -- Yes --> Record[Record payment in transaction]
    Record --> Pay
    Pay -- No --> Close[Set invoice PAID, reservation CHECKED_OUT]

    Close --> Clean[Set room CLEANING, create housekeeping task]
    Clean --> Ready{Housekeeping task Done?}
    Ready -- No --> Clean
    Ready -- Yes --> Avail[Set room AVAILABLE]
    Avail --> EndYes([End])
```

## Notes

- Decision nodes map to business rules in [Phase 1 section 8](../phase1/Phase1_Requirements_and_Planning.md#8-main-system-workflows).
- Check-in and check-out each run as one transaction (see [sequence diagram 3.4](03-sequence-diagrams.md#34-check-out-with-invoice-and-payment)).
- The loop back from `Pay` to `Method` on an invalid amount shows that the payment step is retryable, not fatal.
