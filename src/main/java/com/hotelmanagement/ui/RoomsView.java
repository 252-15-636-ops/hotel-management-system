package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.service.AppServices;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Room catalogue: add, edit, deactivate, and change status within the allowed transitions (FR-03). */
public final class RoomsView extends VBox {

    private final Shell shell;
    private final TableView<Room> table = Ui.table();
    private final TextField search = Ui.search("Search room number or category");
    private List<Room> all = List.of();

    public RoomsView(Shell shell) {
        super(12);
        this.shell = shell;
        boolean canManage = AppServices.get().auth.can(Permission.ROOM_MANAGE);
        boolean canStatus = AppServices.get().auth.can(Permission.ROOM_STATUS_UPDATE);

        table.getColumns().addAll(
                Ui.col("Room", Room::getRoomNumber, 90),
                Ui.col("Floor", Room::getFloor, 60),
                Ui.col("Category", r -> r.getCategory().getDisplayName(), 140),
                Ui.col("Beds", Room::getBedConfiguration, 140),
                Ui.col("Guests", Room::getCapacity, 70),
                Ui.col("Price / night", r -> r.getPricePerNight().format(), 110),
                Ui.col("Status", Room::getStatus, 110),
                Ui.col("Active", r -> r.isActive() ? "Yes" : "No", 70));

        search.textProperty().addListener((o, a, b) -> applyFilter());

        javafx.scene.layout.HBox bar = Ui.toolbar(search, Ui.spacer());
        if (canManage) {
            bar.getChildren().addAll(Ui.button("Add room", this::addRoom, "btn-primary"),
                    Ui.button("Edit selected", this::editRoom));
        }
        if (canStatus) {
            bar.getChildren().add(Ui.button("Change status", this::changeStatus));
        }
        getChildren().addAll(Ui.heading("Rooms"), bar, table);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().rooms.list(true), rooms -> {
            all = rooms;
            applyFilter();
        });
    }

    private void applyFilter() {
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        table.getItems().setAll(all.stream()
                .filter(r -> q.isEmpty() || r.getRoomNumber().contains(q)
                        || r.getCategory().getDisplayName().toLowerCase().contains(q))
                .toList());
    }

    private void addRoom() {
        GridPane g = Ui.form();
        TextField number = new TextField();
        ComboBox<RoomCategory> category = new ComboBox<>(javafx.collections.FXCollections.observableArrayList(RoomCategory.values()));
        category.getSelectionModel().select(RoomCategory.STANDARD);
        Spinner<Integer> floor = new Spinner<>(0, 60, 1);
        Spinner<Integer> capacity = new Spinner<>(1, 10, 2);
        TextField price = new TextField("3500");
        TextField beds = new TextField();
        beds.setPromptText("Leave empty for the category default");
        TextField description = new TextField();
        int row = 0;
        g.addRow(row++, new javafx.scene.control.Label("Room number"), number);
        g.addRow(row++, new javafx.scene.control.Label("Category"), category);
        g.addRow(row++, new javafx.scene.control.Label("Floor"), floor);
        g.addRow(row++, new javafx.scene.control.Label("Guests"), capacity);
        g.addRow(row++, new javafx.scene.control.Label("Price per night"), price);
        g.addRow(row++, new javafx.scene.control.Label("Beds"), beds);
        g.addRow(row, new javafx.scene.control.Label("Description"), description);

        var dialog = Ui.dialog("Add room", g);
        dialog.showAndWait().filter(ok -> ok).ifPresent(ok -> {
            String num = number.getText().trim();
            BigDecimal p;
            try {
                p = new BigDecimal(price.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Price must be a number");
                return;
            }
            int fl = floor.getValue();
            int cap = capacity.getValue();
            RoomCategory cat = category.getValue();
            Ui.async(() -> AppServices.get().rooms.add(num, cat, fl, p, cap, beds.getText(), description.getText()),
                    r -> {
                        shell.toast("Room " + r.getRoomNumber() + " added", false);
                        refresh();
                    });
        });
    }

    private void editRoom() {
        Room room = table.getSelectionModel().getSelectedItem();
        if (room == null) {
            Ui.info("Select a room first");
            return;
        }
        GridPane g = Ui.form();
        TextField price = new TextField(room.getPricePerNight().toBigDecimal().toPlainString());
        Spinner<Integer> capacity = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 10, room.getCapacity()));
        TextField beds = new TextField(room.getBedConfiguration());
        TextField description = new TextField(room.getDescription() == null ? "" : room.getDescription());
        CheckBox active = new CheckBox("Room is in use (uncheck to deactivate)");
        active.setSelected(room.isActive());
        g.addRow(0, new javafx.scene.control.Label("Price per night"), price);
        g.addRow(1, new javafx.scene.control.Label("Guests"), capacity);
        g.addRow(2, new javafx.scene.control.Label("Beds"), beds);
        g.addRow(3, new javafx.scene.control.Label("Description"), description);
        g.add(active, 1, 4);

        Ui.dialog("Edit room " + room.getRoomNumber(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            BigDecimal p;
            try {
                p = new BigDecimal(price.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Price must be a number");
                return;
            }
            Ui.async(() -> {
                AppServices.get().rooms.update(room.getId(), p, capacity.getValue(), beds.getText(),
                        description.getText(), active.isSelected());
                return null;
            }, r -> {
                shell.toast("Room " + room.getRoomNumber() + " saved", false);
                refresh();
            });
        });
    }

    private void changeStatus() {
        Room room = table.getSelectionModel().getSelectedItem();
        if (room == null) {
            Ui.info("Select a room first");
            return;
        }
        ComboBox<RoomStatus> status = new ComboBox<>(javafx.collections.FXCollections.observableArrayList(RoomStatus.values()));
        status.setValue(room.getStatus());
        GridPane g = Ui.form();
        g.addRow(0, new javafx.scene.control.Label("New status"), status);
        g.addRow(1, Ui.muted("Current: " + room.getStatus() + ". Allowed next: " + room.getStatus().allowedTransitions()));
        Ui.dialog("Change status of room " + room.getRoomNumber(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            RoomStatus next = status.getValue();
            if (next == null || next == room.getStatus()) {
                return;
            }
            Ui.async(() -> {
                AppServices.get().rooms.changeStatus(room.getId(), next);
                return null;
            }, r -> {
                shell.toast("Room " + room.getRoomNumber() + " is now " + next, false);
                refresh();
            });
        });
    }
}
