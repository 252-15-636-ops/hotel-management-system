package com.hotelmanagement.ui;

import com.hotelmanagement.repository.InventoryRepository.ItemRow;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Stock items with low-stock highlighting, stock in and out, and new items (FR-11). */
public final class InventoryView extends VBox {

    private final Shell shell;
    private final TableView<ItemRow> items = Ui.table();
    private final CheckBox lowOnly = new CheckBox("Low stock only");

    public InventoryView(Shell shell) {
        super(12);
        this.shell = shell;
        lowOnly.setOnAction(e -> refresh());

        items.getColumns().addAll(
                Ui.col("SKU", ItemRow::sku, 120),
                Ui.col("Item", ItemRow::name, 200),
                Ui.col("Category", ItemRow::category, 170),
                Ui.col("On hand", ItemRow::quantity, 90),
                Ui.col("Reorder at", ItemRow::reorderLevel, 90),
                Ui.col("Supplier", ItemRow::supplier, 170),
                Ui.col("Unit cost", r -> r.unitCost().format(), 100),
                Ui.col("Stock", r -> r.lowStock() ? "LOW" : "OK", 80));

        HBox bar = Ui.toolbar(lowOnly, Ui.spacer(),
                Ui.button("Add item", this::addItem, "btn-primary"),
                Ui.button("Stock in", () -> movement(true)),
                Ui.button("Stock out", () -> movement(false)));
        getChildren().addAll(Ui.heading("Inventory"), bar, items);
        refresh();
    }

    public void refresh() {
        boolean low = lowOnly.isSelected();
        Ui.async(() -> AppServices.get().inventory.items(low), (List<ItemRow> rows) -> items.getItems().setAll(rows));
    }

    private void addItem() {
        Ui.async(() -> AppServices.get().inventory.categories(), (List<String> cats) ->
                Ui.async(() -> AppServices.get().inventory.suppliers(), (List<String> suppliers) -> {
                    TextField sku = new TextField();
                    sku.setPromptText("LIN-TOW-002");
                    TextField name = new TextField();
                    ComboBox<String> category = new ComboBox<>(FXCollections.observableArrayList(cats));
                    category.setValue(cats.isEmpty() ? null : cats.get(0));
                    TextField unit = new TextField("piece");
                    TextField opening = new TextField("0");
                    TextField reorder = new TextField("10");
                    TextField cost = new TextField("0");
                    ComboBox<String> supplier = new ComboBox<>(FXCollections.observableArrayList(suppliers));
                    GridPane g = Ui.form();
                    g.addRow(0, new Label("SKU *"), sku);
                    g.addRow(1, new Label("Name *"), name);
                    g.addRow(2, new Label("Category"), category);
                    g.addRow(3, new Label("Unit"), unit);
                    g.addRow(4, new Label("Opening quantity"), opening);
                    g.addRow(5, new Label("Reorder level"), reorder);
                    g.addRow(6, new Label("Unit cost"), cost);
                    g.addRow(7, new Label("Supplier"), supplier);
                    Ui.dialog("Add inventory item", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                        try {
                            int open = Integer.parseInt(opening.getText().trim());
                            int level = Integer.parseInt(reorder.getText().trim());
                            BigDecimal unitCost = new BigDecimal(cost.getText().trim());
                            Ui.async(() -> {
                                AppServices.get().inventory.addItem(sku.getText().trim(), name.getText(),
                                        category.getValue(), unit.getText(), open, level, unitCost, supplier.getValue());
                                return null;
                            }, x -> {
                                shell.toast("Item added", false);
                                refresh();
                            });
                        } catch (NumberFormatException e) {
                            Ui.error("Quantities must be whole numbers and cost a number");
                        }
                    });
                }));
    }

    private void movement(boolean in) {
        ItemRow row = items.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select an item first");
            return;
        }
        TextField qty = new TextField("1");
        TextField reference = new TextField();
        reference.setPromptText(in ? "Goods received note or purchase order" : "What it was used for");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Quantity"), qty);
        g.addRow(1, new Label("Reference"), reference);
        g.add(Ui.muted("On hand now: " + row.quantity()), 1, 2);
        Ui.dialog((in ? "Stock in: " : "Stock out: ") + row.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            int value;
            try {
                value = Integer.parseInt(qty.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Quantity must be a whole number");
                return;
            }
            String ref = reference.getText();
            Ui.async(() -> {
                if (in) {
                    AppServices.get().inventory.stockIn(row.sku(), value, ref);
                } else {
                    AppServices.get().inventory.stockOut(row.sku(), value, ref);
                }
                return null;
            }, x -> {
                shell.toast((in ? "Received " : "Issued ") + value + " of " + row.name(), false);
                refresh();
            });
        });
    }
}
