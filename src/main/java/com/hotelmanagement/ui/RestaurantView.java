package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.repository.RestaurantRepository.MenuRow;
import com.hotelmanagement.repository.RestaurantRepository.OrderRow;
import com.hotelmanagement.service.AppServices;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ComboBox;
import javafx.collections.FXCollections;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Menu, restaurant orders, and posting served orders to guest bills (FR-09). */
public final class RestaurantView extends VBox {

    private final Shell shell;
    private final TableView<MenuRow> menu = Ui.table();
    private final TableView<OrderRow> orders = Ui.table();

    public RestaurantView(Shell shell) {
        super(12);
        this.shell = shell;

        menu.getColumns().addAll(
                Ui.col("Category", MenuRow::category, 140),
                Ui.col("Item", MenuRow::name, 200),
                Ui.col("Price", m -> m.price().format(), 110),
                Ui.col("Available", m -> m.available() ? "Yes" : "No", 90));
        menu.setPrefHeight(230);

        orders.getColumns().addAll(
                Ui.col("Order", OrderRow::orderNumber, 170),
                Ui.col("Location", OrderRow::location, 140),
                Ui.col("Status", OrderRow::status, 110),
                Ui.col("Total", o -> o.total().format(), 110),
                Ui.col("On bill", o -> o.posted() ? "Yes" : "No", 80),
                Ui.col("Placed", o -> o.placedAt().toLocalTime().withNano(0), 90));

        HBox menuBar = Ui.toolbar(Ui.spacer());
        if (AppServices.get().auth.can(Permission.MENU_MANAGE)) {
            menuBar.getChildren().addAll(Ui.button("Toggle availability", this::toggleAvailability));
        }
        HBox orderBar = Ui.toolbar(Ui.button("New order", this::newOrder, "btn-primary"),
                Ui.button("Mark preparing", () -> advance(RestaurantOrder.Status.PREPARING)),
                Ui.button("Mark served", () -> advance(RestaurantOrder.Status.SERVED)),
                Ui.button("Cancel order", () -> advance(RestaurantOrder.Status.CANCELLED), "btn-danger"),
                Ui.spacer());
        if (AppServices.get().auth.can(Permission.INVOICE_MANAGE)) {
            orderBar.getChildren().add(Ui.button("Post to bill", this::postToBill));
        }

        getChildren().addAll(Ui.heading("Restaurant"), Ui.muted("Menu"), menuBar, menu,
                Ui.muted("Orders"), orderBar, orders);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().restaurant.menu(false), (List<MenuRow> rows) -> menu.getItems().setAll(rows));
        Ui.async(() -> AppServices.get().restaurant.orders(null), (List<OrderRow> rows) -> orders.getItems().setAll(rows));
    }

    private void toggleAvailability() {
        MenuRow m = menu.getSelectionModel().getSelectedItem();
        if (m == null) {
            Ui.info("Select a menu item first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().restaurant.setAvailability(m.id(), !m.available());
            return m.id();
        }, x -> {
            shell.toast(m.name() + (m.available() ? " is now unavailable" : " is now available"), false);
            refresh();
        });
    }

    private void newOrder() {
        Ui.async(() -> AppServices.get().restaurant.menu(true), (List<MenuRow> items) -> Ui.async(
                () -> AppServices.get().rooms.list(false), (List<Room> rooms) -> {
                    ComboBox<Room> room = new ComboBox<>(FXCollections.observableArrayList(rooms));
                    room.setPromptText("Room service (optional)");
                    TextField table = new TextField();
                    table.setPromptText("Or table, for example T-04");
                    GridPane g = Ui.form();
                    g.addRow(0, new Label("Room"), room);
                    g.addRow(1, new Label("Table"), table);
                    Map<MenuRow, Spinner<Integer>> qty = new HashMap<>();
                    int row = 2;
                    for (MenuRow item : items) {
                        Spinner<Integer> s = new Spinner<>(0, 20, 0);
                        s.setPrefWidth(90);
                        qty.put(item, s);
                        g.addRow(row++, new Label(item.name() + "  (" + item.price().format() + ")"), s);
                    }
                    Ui.dialog("New restaurant order", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                        Map<Long, Integer> chosen = new HashMap<>();
                        qty.forEach((item, spinner) -> {
                            if (spinner.getValue() != null && spinner.getValue() > 0) {
                                chosen.put(item.id(), spinner.getValue());
                            }
                        });
                        Long roomId = room.getValue() == null ? null : room.getValue().getId();
                        String tableLabel = table.getText().isBlank() ? null : table.getText().trim();
                        Ui.async(() -> AppServices.get().restaurant.placeOrder(roomId, tableLabel, chosen), number -> {
                            shell.toast("Order " + number + " placed", false);
                            refresh();
                        });
                    });
                }));
    }

    private void advance(RestaurantOrder.Status next) {
        OrderRow o = orders.getSelectionModel().getSelectedItem();
        if (o == null) {
            Ui.info("Select an order first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().restaurant.advance(o.id(), next);
            return o.id();
        }, x -> {
            shell.toast("Order " + o.orderNumber() + " is " + next.name().toLowerCase(), false);
            refresh();
        });
    }

    private void postToBill() {
        OrderRow o = orders.getSelectionModel().getSelectedItem();
        if (o == null) {
            Ui.info("Select an order first");
            return;
        }
        Ui.async(() -> AppServices.get().restaurant.postToBill(o.id()), (Invoice inv) -> {
            shell.toast("Posted to bill " + inv.getInvoiceNumber(), false);
            refresh();
        });
    }
}
