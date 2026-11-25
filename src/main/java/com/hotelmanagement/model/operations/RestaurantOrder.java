package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A restaurant order for a room (room service) or a table. Lines keep the name and
 * price at the time of ordering, so later menu changes do not alter past bills.
 */
public final class RestaurantOrder extends BaseEntity {

    public enum Status { PLACED, PREPARING, SERVED, CANCELLED }

    /** One line of an order. */
    public record Line(long menuItemId, String name, int quantity, Money unitPrice) {
        public Line {
            if (quantity < 1) {
                throw new IllegalArgumentException("Quantity must be at least 1");
            }
        }

        public Money total() {
            return unitPrice.multiply(quantity);
        }
    }

    private final String orderNumber;
    private final Long roomId;
    private final String tableLabel;
    private final List<Line> lines = new ArrayList<>();
    private Status status = Status.PLACED;
    private boolean postedToInvoice;

    public RestaurantOrder(String orderNumber, Long roomId, String tableLabel) throws ValidationException {
        if (roomId == null && (tableLabel == null || tableLabel.isBlank())) {
            throw new ValidationException("An order needs a room or a table");
        }
        this.orderNumber = orderNumber;
        this.roomId = roomId;
        this.tableLabel = tableLabel;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Long getRoomId() {
        return roomId;
    }

    public String getTableLabel() {
        return tableLabel;
    }

    public Status getStatus() {
        return status;
    }

    public void restoreStatus(Status status) {
        this.status = status;
    }

    public void addLine(Line line) throws InvalidReservationException {
        if (status == Status.CANCELLED || status == Status.SERVED) {
            throw new InvalidReservationException("Items cannot be added to a " + status.name().toLowerCase() + " order");
        }
        lines.add(line);
    }

    public List<Line> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public void restoreLines(List<Line> loaded) {
        lines.clear();
        lines.addAll(loaded);
    }

    public Money total() {
        Money sum = Money.ZERO;
        for (Line line : lines) {
            sum = sum.add(line.total());
        }
        return sum;
    }

    public void advance(Status next) throws InvalidReservationException {
        boolean ok = switch (status) {
            case PLACED -> next == Status.PREPARING || next == Status.CANCELLED;
            case PREPARING -> next == Status.SERVED || next == Status.CANCELLED;
            default -> false;
        };
        if (!ok) {
            throw new InvalidReservationException("Order cannot move from " + status + " to " + next);
        }
        status = next;
    }

    public boolean isPostedToInvoice() {
        return postedToInvoice;
    }

    public void markPosted() {
        this.postedToInvoice = true;
    }

    public void restorePosted(boolean posted) {
        this.postedToInvoice = posted;
    }
}
