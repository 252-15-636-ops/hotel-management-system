package com.hotelmanagement.model;

import com.hotelmanagement.exception.InsufficientStockException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.InvalidRoomStatusTransitionException;
import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.billing.BankTransferPayment;
import com.hotelmanagement.model.billing.CardPayment;
import com.hotelmanagement.model.billing.CashPayment;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.MobilePayment;
import com.hotelmanagement.model.billing.Payment;
import com.hotelmanagement.model.billing.PaymentFactory;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.operations.InventoryItem;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomFactory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.user.Accountant;
import com.hotelmanagement.model.user.Administrator;
import com.hotelmanagement.model.user.HousekeepingStaff;
import com.hotelmanagement.model.user.Receptionist;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.model.user.UserFactory;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the domain rules. No database is needed. */
class ModelRulesTest {

    // ---- Money and dates -------------------------------------------------

    @Test
    void moneyRoundsToTwoDecimalsHalfUp() {
        assertEquals("10.01", Money.of("10.005").toString());
        assertEquals("1,234.50", Money.of("1234.5").format());
    }

    @Test
    void moneyPercentIsExact() {
        assertEquals(Money.of("1040.00"), Money.of("10400").percent(BigDecimal.valueOf(10)));
    }

    @Test
    void dateRangeRejectsEndBeforeStart() {
        assertThrows(ValidationException.class,
                () -> new DateRange(LocalDate.of(2031, 3, 10), LocalDate.of(2031, 3, 10)));
    }

    @Test
    void dateRangeHalfOpenOverlapAllowsSameDayTurnover() throws Exception {
        DateRange first = new DateRange(LocalDate.of(2031, 3, 10), LocalDate.of(2031, 3, 12));
        DateRange turnover = new DateRange(LocalDate.of(2031, 3, 12), LocalDate.of(2031, 3, 14));
        DateRange clash = new DateRange(LocalDate.of(2031, 3, 11), LocalDate.of(2031, 3, 13));
        assertFalse(first.overlaps(turnover));
        assertTrue(first.overlaps(clash));
        assertEquals(2, first.nights());
    }

    // ---- Room lifecycle ---------------------------------------------------

    @Test
    void roomStatusFollowsAllowedTransitions() throws Exception {
        Room room = RoomFactory.create(RoomCategory.DELUXE, "201", 2, Money.of(5500));
        room.changeStatus(RoomStatus.RESERVED);
        room.changeStatus(RoomStatus.OCCUPIED);
        room.changeStatus(RoomStatus.CLEANING);
        room.changeStatus(RoomStatus.AVAILABLE);
        assertEquals(RoomStatus.AVAILABLE, room.getStatus());
    }

    @Test
    void invalidRoomTransitionIsRejected() throws Exception {
        Room room = RoomFactory.create(RoomCategory.STANDARD, "101", 1, Money.of(3500));
        // AVAILABLE -> CLEANING is not in the transition table
        assertThrows(InvalidRoomStatusTransitionException.class, () -> room.changeStatus(RoomStatus.CLEANING));
        assertEquals(RoomStatus.AVAILABLE, room.getStatus());
    }

    @Test
    void occupiedRoomCannotBecomeAvailableDirectly() {
        assertFalse(RoomStatus.OCCUPIED.canTransitionTo(RoomStatus.AVAILABLE));
        assertTrue(RoomStatus.OCCUPIED.canTransitionTo(RoomStatus.CLEANING));
    }

    @Test
    void transitionExceptionNamesTheRoom() throws Exception {
        Room room = RoomFactory.create(RoomCategory.STANDARD, "102", 1, Money.of(3500));
        room.restoreStatus(RoomStatus.OCCUPIED);
        InvalidRoomStatusTransitionException e = assertThrows(InvalidRoomStatusTransitionException.class,
                () -> room.changeStatus(RoomStatus.AVAILABLE));
        assertTrue(e.getMessage().contains("102"));
    }

    @Test
    void roomNumberMustBeDigits() {
        assertThrows(ValidationException.class,
                () -> RoomFactory.create(RoomCategory.STANDARD, "A1", 1, Money.of(3500)));
    }

    @Test
    void eachCategoryBuildsItsOwnSubclass() throws Exception {
        for (RoomCategory c : RoomCategory.values()) {
            Room room = RoomFactory.create(c, "301", 3, Money.of(1000));
            assertEquals(c, room.getCategory(), "subclass must report its own category");
        }
    }

    // ---- Payments (inheritance and polymorphism) -------------------------

    @Test
    void cashPaymentNeedsNoReference() throws Exception {
        Payment p = new CashPayment(1, Money.of(100), null, null);
        assertEquals(PaymentMethod.CASH, p.getMethod());
        p.process();
    }

    @Test
    void cardPaymentRejectsFullCardNumber() {
        PaymentFailedException e = assertThrows(PaymentFailedException.class,
                () -> new CardPayment(1, Money.of(100), "4111111111111111", null));
        assertTrue(e.getMessage().contains("Full card numbers"));
    }

    @Test
    void cardPaymentAcceptsLastFourDigits() throws Exception {
        assertEquals("1111", new CardPayment(1, Money.of(100), "1111", null).getReference());
    }

    @Test
    void bankTransferNeedsBankReference() {
        assertThrows(PaymentFailedException.class, () -> new BankTransferPayment(1, Money.of(50), "AB", null));
    }

    @Test
    void mobilePaymentNeedsProviderTransactionId() {
        assertThrows(PaymentFailedException.class, () -> new MobilePayment(1, Money.of(50), "bad id!", null));
    }

    @Test
    void paymentAmountMustBePositive() {
        assertThrows(PaymentFailedException.class, () -> new CashPayment(1, Money.ZERO, null, null));
    }

    @Test
    void factoryReturnsTheMatchingSubclass() throws Exception {
        Payment p = PaymentFactory.create(PaymentMethod.MOBILE_FINANCIAL, 7, Money.of(900), "MFS-778899");
        assertTrue(p instanceof MobilePayment);
        assertEquals(7, p.getInvoiceId());
    }

    // ---- Invoice arithmetic ----------------------------------------------

    @Test
    void invoiceTotalsIncludeDiscountBeforeTax() throws Exception {
        Invoice inv = new Invoice("INV-T1", null, null, BigDecimal.valueOf(10));
        inv.addItem(new InvoiceItem(InvoiceItem.Type.ROOM, "Suite, 2 nights", 2, Money.of(14000), null, null));
        inv.setDiscount(Money.of(2800));
        assertEquals(Money.of(28000), inv.subtotal());
        assertEquals(Money.of(2520), inv.taxAmount());          // 10% of (28000 - 2800)
        assertEquals(Money.of(27720), inv.total());
        assertEquals(InvoiceStatus.OPEN, inv.getStatus());
    }

    @Test
    void paymentCannotExceedBalance() throws Exception {
        Invoice inv = new Invoice("INV-T2", null, null, BigDecimal.ZERO);
        inv.addItem(new InvoiceItem(InvoiceItem.Type.SERVICE, "Laundry", 1, Money.of(500), null, null));
        assertThrows(PaymentFailedException.class, () -> inv.applyPayment(Money.of(501)));
        inv.applyPayment(Money.of(200));
        assertEquals(InvoiceStatus.PARTIALLY_PAID, inv.getStatus());
        assertEquals(Money.of(300), inv.balanceDue());
        inv.applyPayment(Money.of(300));
        assertEquals(InvoiceStatus.PAID, inv.getStatus());
        assertTrue(inv.balanceDue().isZero());
    }

    @Test
    void refundCannotExceedPaidAmount() throws Exception {
        Invoice inv = new Invoice("INV-T3", null, null, BigDecimal.ZERO);
        inv.addItem(new InvoiceItem(InvoiceItem.Type.SERVICE, "Minibar", 1, Money.of(100), null, null));
        inv.applyPayment(Money.of(100));
        assertThrows(PaymentFailedException.class, () -> inv.applyRefund(Money.of(101)));
        inv.applyRefund(Money.of(40));
        assertEquals(InvoiceStatus.PARTIALLY_PAID, inv.getStatus());
        assertEquals(Money.of(40), inv.balanceDue());
    }

    @Test
    void invoiceItemQuantityMustBeAtLeastOne() {
        assertThrows(ValidationException.class,
                () -> new InvoiceItem(InvoiceItem.Type.SERVICE, "x", 0, Money.of(1), null, null));
    }

    // ---- Reservations -----------------------------------------------------

    @Test
    void percentDiscountIsCappedAtRoomCharge() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        r.addRoom(new Reservation.RoomLine(1, "101", Money.of(3500)));
        r.setDiscount(Reservation.DiscountType.PERCENT, BigDecimal.valueOf(10));
        assertEquals(Money.of(7000), r.roomCharge());
        assertEquals(Money.of(700), r.discountFor(r.roomCharge()));
        assertEquals(Money.of(6300), r.estimateBeforeTax());
    }

    @Test
    void fixedDiscountNeverExceedsCharge() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 2)));
        r.addRoom(new Reservation.RoomLine(1, "101", Money.of(3500)));
        r.setDiscount(Reservation.DiscountType.FIXED, BigDecimal.valueOf(9000));
        assertEquals(Money.of(3500), r.discountFor(r.roomCharge()));
    }

    @Test
    void reservationStatusMovesFollowTheRules() {
        assertTrue(ReservationStatus.CONFIRMED.canMoveTo(ReservationStatus.CHECKED_IN));
        assertFalse(ReservationStatus.CHECKED_IN.canMoveTo(ReservationStatus.CANCELLED));
        assertFalse(ReservationStatus.CANCELLED.canMoveTo(ReservationStatus.CONFIRMED));
    }

    @Test
    void cancelledReservationCannotBeCheckedIn() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        r.cancel("Plans changed");
        assertThrows(InvalidReservationException.class, () -> r.moveTo(ReservationStatus.CHECKED_IN));
    }

    @Test
    void cancellationNeedsAReason() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        assertThrows(ValidationException.class, () -> r.cancel("  "));
    }

    @Test
    void datesCannotChangeAfterCheckIn() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        r.restoreStatus(ReservationStatus.CHECKED_IN);
        assertThrows(InvalidReservationException.class,
                () -> r.changeStay(new DateRange(LocalDate.of(2031, 1, 2), LocalDate.of(2031, 1, 4))));
    }

    // ---- Inventory ---------------------------------------------------------

    @Test
    void stockCannotGoNegative() throws Exception {
        InventoryItem item = new InventoryItem("LIN-TOW-001", "Bath towel", "piece", 5, 10, Money.of(350));
        assertTrue(item.isLowStock());
        assertThrows(InsufficientStockException.class, () -> item.stockOut(6));
        item.stockOut(5);
        assertEquals(0, item.getQuantityOnHand());
    }

    // ---- Users (inheritance, lockout) -------------------------------------

    @Test
    void roleSubclassesOverrideDashboardTitle() throws Exception {
        User admin = new Administrator("admin", "Admin");
        User housekeeping = new HousekeepingStaff("hkeeper", "Kamal");
        assertNotEquals(admin.dashboardTitle(), housekeeping.dashboardTitle());
        assertEquals(Role.HOUSEKEEPING, housekeeping.getRole());
    }

    @Test
    void factoryBuildsCorrectSubclass() throws Exception {
        User u = UserFactory.create(Role.ACCOUNTANT, "acc", "Sadia");
        assertTrue(u instanceof Accountant);
    }

    @Test
    void accountLocksAfterFailedAttempts() throws Exception {
        User u = new Receptionist("reception", "Rahim");
        LocalDateTime now = LocalDateTime.of(2031, 1, 1, 9, 0);
        for (int i = 0; i < 5; i++) {
            u.recordFailedAttempt(5, 15, now);
        }
        assertTrue(u.isLocked(now.plusMinutes(10)));
        assertFalse(u.isLocked(now.plusMinutes(16)));
    }

    @Test
    void successfulLoginClearsLock() throws Exception {
        User u = new Receptionist("reception", "Rahim");
        LocalDateTime now = LocalDateTime.of(2031, 1, 1, 9, 0);
        u.recordFailedAttempt(1, 15, now);
        assertTrue(u.isLocked(now));
        u.recordSuccessfulLogin(now);
        assertFalse(u.isLocked(now));
        assertEquals(0, u.getFailedAttempts());
    }

    @Test
    void passwordMustBeStoredAsBCryptHash() throws Exception {
        User u = new Receptionist("reception", "Rahim");
        assertThrows(IllegalArgumentException.class, () -> u.setPasswordHash("plain-text"));
        u.setPasswordHash("$2a$12$abcdefghijklmnopqrstuuabcdefghijklmnopqrstuvwxyz0123");
    }

    @Test
    void usernameRejectsSpaces() {
        assertThrows(ValidationException.class, () -> new Receptionist("bad name", "Rahim"));
    }
}
