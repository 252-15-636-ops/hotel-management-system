package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.InventoryItem;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.InventoryRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.List;

/** Stock items, suppliers, stock-in and stock-out (FR-11). Quantity can never go negative. */
public final class InventoryService {

    private final InventoryRepository inventory = new InventoryRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public InventoryService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<InventoryRepository.ItemRow> items(boolean lowStockOnly) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        return Database.read(c -> inventory.listItems(c, lowStockOnly));
    }

    public List<String> categories() throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        return Database.read(inventory::categoryNames);
    }

    public List<String> suppliers() throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        return Database.read(inventory::supplierNames);
    }

    public void addItem(String sku, String name, String category, String unit, int openingQuantity,
                        int reorderLevel, BigDecimal unitCost, String supplierName) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        InventoryItem item = new InventoryItem(sku, name, unit, openingQuantity, reorderLevel, Money.of(unitCost));
        Database.transact(c -> {
            long categoryId = inventory.categoryId(c, category);
            Long supplierId = supplierName == null ? null : inventory.supplierId(c, supplierName).orElse(null);
            long id = inventory.insertItem(c, item, categoryId, supplierId);
            audit.record(c, "STOCK_ITEM_ADDED", "INVENTORY_ITEM", id, sku + " " + name);
            return null;
        });
    }

    public void stockIn(String sku, int quantity, String reference) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            InventoryItem item = inventory.findBySku(c, sku).orElseThrow(() -> new ValidationException("Unknown SKU " + sku));
            item.stockIn(quantity);
            inventory.recordMovement(c, item.getId(), item.getQuantityOnHand(), "STOCK_IN", quantity, reference, userId);
            audit.record(c, "STOCK_IN", "INVENTORY_ITEM", item.getId(), sku + " +" + quantity);
            return null;
        });
    }

    public void stockOut(String sku, int quantity, String reference) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            InventoryItem item = inventory.findBySku(c, sku).orElseThrow(() -> new ValidationException("Unknown SKU " + sku));
            item.stockOut(quantity);
            inventory.recordMovement(c, item.getId(), item.getQuantityOnHand(), "STOCK_OUT", quantity, reference, userId);
            audit.record(c, "STOCK_OUT", "INVENTORY_ITEM", item.getId(), sku + " -" + quantity);
            return null;
        });
    }
}
