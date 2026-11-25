package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.RestaurantRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end stay, as a receptionist, restaurant staff and accountant would run it:
 * book, check in, order food, check out, take a card payment, refund part of it, collect the rest.
 * Each step checks the money and the room status. This is the GUI workflow test in code form (Phase 1, section 14).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WorkflowDbTest {

    private static long guestId;
    private static long reservationId;
    private static long invoiceId;
    private static final String ROOM = "402";

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    @Order(1)
    void step1_receptionistBooksAndChecksInGuest() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        Guest guest = AppServices.get().guests.register("TEST Workflow Guest", "+8801700000077", "wf@example.com",
                "Gulshan, Dhaka", "Bangladeshi", Guest.IdType.PASSPORT, "TEST-WF-" + System.nanoTime());
        guestId = guest.getId();

        long roomId = room(ROOM).getId();
        LocalDate today = LocalDate.now();
        Reservation r = AppServices.get().reservations.book(new BookingRequest(guestId,
                new DateRange(today, today.plusDays(2)), List.of(roomId), 2, 0,
                Reservation.DiscountType.NONE, BigDecimal.ZERO, "Quiet room"));
        reservationId = r.getId();
        assertEquals("CONFIRMED", r.getStatus().name());
        assertEquals(2, r.getStay().nights());

        AppServices.get().frontDesk.checkIn(reservationId);
        assertEquals(RoomStatus.OCCUPIED, room(ROOM).getStatus());
        TestDb.signOut();
    }

    @Test
    @Order(2)
    void step2_restaurantPostsRoomServiceToTheBill() throws Exception {
        TestDb.signIn("restaurant", "Restaurant@123");
        long menuId = AppServices.get().restaurant.menu(true).stream()
                .filter(m -> m.name().equals("Chicken Biryani")).findFirst().orElseThrow().id();
        long roomId = room(ROOM).getId();

        String number = AppServices.get().restaurant.placeOrder(roomId, null, Map.of(menuId, 2));
        assertTrue(number.startsWith("ORD-"), number);

        RestaurantRepository.OrderRow order = AppServices.get().restaurant.orders(null).stream()
                .filter(o -> o.orderNumber().equals(number)).findFirst().orElseThrow();
        AppServices.get().restaurant.advance(order.id(), RestaurantOrder.Status.PREPARING);
        AppServices.get().restaurant.advance(order.id(), RestaurantOrder.Status.SERVED);

        Invoice inv = AppServices.get().restaurant.postToBill(order.id());
        invoiceId = inv.getId();
        assertEquals(new BigDecimal("1300.00"), inv.subtotal().toBigDecimal(), "Two biryani at 650 = 1300");

        assertThrows(com.hotelmanagement.exception.InvalidReservationException.class,
                () -> AppServices.get().restaurant.postToBill(order.id()), "An order posts only once");
        TestDb.signOut();
    }

    @Test
    @Order(3)
    void step3_receptionistChecksOutAndBillIsFinalised() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        Invoice inv = AppServices.get().frontDesk.checkOut(reservationId);
        invoiceId = inv.getId();

        // Two nights at 30,000 = 60,000; restaurant 1,300; subtotal 61,300; tax 10% = 6,130; total 67,430.
        assertEquals(new BigDecimal("61300.00"), inv.subtotal().toBigDecimal());
        assertEquals(new BigDecimal("6130.00"), inv.taxAmount().toBigDecimal());
        assertEquals(new BigDecimal("67430.00"), inv.total().toBigDecimal());
        assertEquals(new BigDecimal("67430.00"), inv.balanceDue().toBigDecimal());
        assertEquals(RoomStatus.CLEANING, room(ROOM).getStatus(), "Room moves to cleaning after check-out");
        TestDb.signOut();
    }

    @Test
    @Order(4)
    void step4_accountantTakesCardPaymentRefundsPartAndCollectsBalance() throws Exception {
        TestDb.signIn("accounts", "Accounts@123");

        Invoice afterCard = AppServices.get().billing.recordPayment(invoiceId, PaymentMethod.CARD,
                new BigDecimal("20000"), "7781");
        assertEquals(InvoiceStatus.PARTIALLY_PAID, afterCard.getStatus());
        assertEquals(new BigDecimal("47430.00"), afterCard.balanceDue().toBigDecimal());

        var detail = AppServices.get().billing.detail(invoiceId);
        long cardPaymentId = detail.refundable().get(0).id();
        Invoice afterRefund = AppServices.get().billing.refund(invoiceId, cardPaymentId,
                new BigDecimal("5000"), "Disputed minibar charge");
        assertEquals(new BigDecimal("52430.00"), afterRefund.balanceDue().toBigDecimal());

        Invoice settled = AppServices.get().billing.recordPayment(invoiceId, PaymentMethod.CASH,
                new BigDecimal("52430"), null);
        assertEquals(InvoiceStatus.PAID, settled.getStatus());
        assertTrue(settled.balanceDue().isZero());

        assertThrows(PaymentFailedException.class,
                () -> AppServices.get().billing.recordPayment(invoiceId, PaymentMethod.CASH, new BigDecimal("1"), null),
                "A paid invoice takes no further money");
        TestDb.signOut();
    }

    @Test
    @Order(5)
    void step5_receptionistCannotRefund() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        assertThrows(AuthorizationException.class,
                () -> AppServices.get().billing.refund(invoiceId, 1L, BigDecimal.ONE, "not allowed"));
        TestDb.signOut();
    }

    @Test
    @Order(6)
    void step6_refundNeedsAReason() throws Exception {
        TestDb.signIn("accounts", "Accounts@123");
        var detail = AppServices.get().billing.detail(invoiceId);
        assertTrue(detail.payments().size() >= 2, "Payments from earlier steps are on the invoice");
        assertThrows(com.hotelmanagement.exception.ValidationException.class,
                () -> AppServices.get().billing.refund(invoiceId, detail.refundable().isEmpty() ? 0 : detail.refundable().get(0).id(),
                        BigDecimal.ONE, "  "));
        TestDb.signOut();
    }

    /** Reads a room straight from the database. Does not change the signed-in user. */
    private static Room room(String number) throws Exception {
        return Database.read(c -> new RoomRepository().findByNumber(c, number).orElseThrow());
    }
}

