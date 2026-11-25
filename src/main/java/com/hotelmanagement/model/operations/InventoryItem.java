package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InsufficientStockException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

/**
 * A stock item. Quantity on hand can never go negative (checked here and by the
 * database constraint ck_inv_quantity). Low stock is when quantity is at or below the reorder level.
 */
public final class InventoryItem extends BaseEntity {

    private final String sku;
    private final String name;
    private final String unit;
    private int quantityOnHand;
    private final int reorderLevel;
    private final Money unitCost;

    public InventoryItem(String sku, String name, String unit, int quantityOnHand, int reorderLevel, Money unitCost)
            throws ValidationException {
        if (sku == null || !sku.matches("[A-Z0-9-]{3,30}")) {
            throw new ValidationException("SKU must be 3 to 30 uppercase letters, digits or dashes");
        }
        if (name == null || name.isBlank()) {
            throw new ValidationException("Item name is required");
        }
        if (quantityOnHand < 0 || reorderLevel < 0) {
            throw new ValidationException("Quantities cannot be negative");
        }
        this.sku = sku;
        this.name = name.trim();
        this.unit = unit == null || unit.isBlank() ? "piece" : unit.trim();
        this.quantityOnHand = quantityOnHand;
        this.reorderLevel = reorderLevel;
        this.unitCost = unitCost == null ? Money.ZERO : unitCost;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public String getUnit() {
        return unit;
    }

    public int getQuantityOnHand() {
        return quantityOnHand;
    }

    public int getReorderLevel() {
        return reorderLevel;
    }

    public Money getUnitCost() {
        return unitCost;
    }

    public boolean isLowStock() {
        return quantityOnHand <= reorderLevel;
    }

    public void stockIn(int quantity) throws ValidationException {
        if (quantity < 1) {
            throw new ValidationException("Quantity received must be at least 1");
        }
        quantityOnHand += quantity;
    }

    public void stockOut(int quantity) throws InsufficientStockException, ValidationException {
        if (quantity < 1) {
            throw new ValidationException("Quantity issued must be at least 1");
        }
        if (quantity > quantityOnHand) {
            throw new InsufficientStockException("Only " + quantityOnHand + " " + unit + "(s) of " + name + " in stock");
        }
        quantityOnHand -= quantity;
    }
}
