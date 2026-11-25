package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RestaurantRepository;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Restaurant orders for rooms and tables (FR-09). Room orders are posted to the guest's open
 * invoice, which is how restaurant charges reach the bill at check-out.
 */
public final class RestaurantService {

    private final RestaurantRepository restaurant = new RestaurantRepository();
    private final ReservationRepository reservations = new ReservationRepository();
    private final BillingRepository billing = new BillingRepository();
    private final GuestRepository guests = new GuestRepository();
    private final SystemRepository system = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public RestaurantService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<RestaurantRepository.MenuRow> menu(boolean availableOnly) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        return Database.read(c -> restaurant.menu(c, availableOnly));
    }

    public List<RestaurantRepository.OrderRow> orders(String status) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        return Database.read(c -> restaurant.listOrders(c, status));
    }

    public void setAvailability(long menuItemId, boolean available) throws HotelException {
        auth.require(Permission.MENU_MANAGE);
        Database.transact(c -> {
            restaurant.setMenuAvailability(c, menuItemId, available);
            audit.record(c, "MENU_AVAILABILITY", "MENU_ITEM", menuItemId, available ? "available" : "unavailable");
            return null;
        });
    }

    /**
     * Places an order for a room (which must have a guest checked in tonight) or a table.
     * quantities maps menu item id to quantity.
     */
    public String placeOrder(Long roomId, String tableLabel, Map<Long, Integer> quantities) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            if (quantities.isEmpty()) {
                throw new InvalidReservationException("Add at least one item to the order");
            }
            if (roomId != null && reservations.activeReservationForRoomToday(c, roomId).isEmpty()) {
                throw new InvalidReservationException("No guest is checked in to this room tonight");
            }
            RestaurantOrder order = new RestaurantOrder("TMP", roomId, tableLabel);
            for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
                if (entry.getValue() == null || entry.getValue() < 1) {
                    throw new ValidationException("Quantity must be at least 1");
                }
                RestaurantRepository.MenuRow item = restaurant.findMenuItem(c, entry.getKey())
                        .orElseThrow(() -> new ValidationException("Menu item not found"));
                if (!item.available()) {
                    throw new InvalidReservationException(item.name() + " is not available today");
                }
                order.addLine(new RestaurantOrder.Line(item.id(), item.name(), entry.getValue(), item.price()));
            }
            long id = restaurant.insertOrder(c, order, userId);
            for (RestaurantOrder.Line line : order.getLines()) {
                restaurant.insertLine(c, id, line.menuItemId(), line);
            }
            restaurant.saveOrderState(c, id, "PLACED", order.total(), false);
            audit.record(c, "ORDER_PLACED", "RESTAURANT_ORDER", id, order.total().toString());
            return restaurant.findOrder(c, id).orElseThrow().getOrderNumber();
        });
    }

    /** Moves an order along PLACED, PREPARING, SERVED, or cancels it. */
    public void advance(long orderId, RestaurantOrder.Status next) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        Database.transact(c -> {
            RestaurantOrder order = restaurant.findOrder(c, orderId)
                    .orElseThrow(() -> new ValidationException("Order not found"));
            order.advance(next);
            restaurant.saveOrderState(c, orderId, next.name(), order.total(), order.isPostedToInvoice());
            audit.record(c, "ORDER_" + next.name(), "RESTAURANT_ORDER", orderId, order.getOrderNumber());
            return null;
        });
    }

    /**
     * Posts a served order to the bill. Room orders go to the guest's open invoice (created if
     * needed). Table orders get their own walk-in invoice. Each order posts once.
     */
    public Invoice postToBill(long orderId) throws HotelException {
        auth.require(Permission.INVOICE_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            RestaurantOrder order = restaurant.findOrder(c, orderId)
                    .orElseThrow(() -> new ValidationException("Order not found"));
            if (order.getStatus() != RestaurantOrder.Status.SERVED) {
                throw new InvalidReservationException("Only a served order can be posted to a bill");
            }
            if (order.isPostedToInvoice()) {
                throw new InvalidReservationException("This order is already on a bill");
            }

            Invoice inv;
            if (order.getRoomId() != null) {
                long reservationId = reservations.activeReservationForRoomToday(c, order.getRoomId())
                        .orElseThrow(() -> new InvalidReservationException("No guest is checked in to this room"));
                var openId = billing.findOpenInvoiceForRoomStay(c, reservationId);
                if (openId.isPresent()) {
                    inv = billing.findById(c, openId.get()).orElseThrow();
                } else {
                    var reservation = reservations.findById(c, reservationId).orElseThrow();
                    inv = new Invoice("TMP", reservationId, reservation.getGuestId(),
                            SettingsService.taxRate(system.settings(c)));
                    billing.insertInvoice(c, inv, userId);
                }
            } else {
                inv = new Invoice("TMP", null, null, SettingsService.taxRate(system.settings(c)));
                billing.insertInvoice(c, inv, userId);
            }

            InvoiceItem item = new InvoiceItem(InvoiceItem.Type.RESTAURANT,
                    "Restaurant order " + order.getOrderNumber(), 1, order.total(), null, orderId);
            inv.addItem(item);
            billing.insertItem(c, inv.getId(), item);
            billing.saveTotals(c, inv);
            restaurant.saveOrderState(c, orderId, "SERVED", order.total(), true);
            audit.record(c, "ORDER_POSTED", "INVOICE", inv.getId(), order.getOrderNumber() + " " + order.total());
            return billing.findById(c, inv.getId()).orElseThrow();
        });
    }
}
