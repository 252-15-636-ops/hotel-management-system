package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

/** One line on an invoice. The line total is derived, never typed in. */
public final class InvoiceItem {

    public enum Type { ROOM, SERVICE, RESTAURANT, ADJUSTMENT }

    private final Type type;
    private final String description;
    private final int quantity;
    private final Money unitPrice;
    private final Long roomId;
    private final Long restaurantOrderId;

    public InvoiceItem(Type type, String description, int quantity, Money unitPrice,
                       Long roomId, Long restaurantOrderId) throws ValidationException {
        if (type == null) {
            throw new ValidationException("Invoice item type is required");
        }
        if (description == null || description.isBlank()) {
            throw new ValidationException("Invoice item description is required");
        }
        if (quantity < 1) {
            throw new ValidationException("Quantity must be at least 1");
        }
        if (unitPrice == null || unitPrice.isNegative()) {
            throw new ValidationException("Unit price must be zero or more");
        }
        this.type = type;
        this.description = description.trim();
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.roomId = roomId;
        this.restaurantOrderId = restaurantOrderId;
    }

    public Type getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public int getQuantity() {
        return quantity;
    }

    public Money getUnitPrice() {
        return unitPrice;
    }

    public Long getRoomId() {
        return roomId;
    }

    public Long getRestaurantOrderId() {
        return restaurantOrderId;
    }

    public Money lineTotal() {
        return unitPrice.multiply(quantity);
    }
}
