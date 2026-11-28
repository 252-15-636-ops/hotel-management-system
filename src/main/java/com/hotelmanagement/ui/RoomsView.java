package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

/** Room catalogue: add, edit, amenities, photos, deactivate, and status changes (FR-03). */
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
                Ui.col("Room", Room::getRoomNumber, 80),
                Ui.col("Floor", Room::getFloor, 60),
                Ui.col("Category", r -> r.getCategory().getDisplayName(), 130),
                Ui.col("Beds", Room::getBedConfiguration, 130),
                Ui.col("Guests", Room::getCapacity, 70),
                Ui.col("Price / night", r -> r.getPricePerNight().format(), 110),
                Ui.col("Status", Room::getStatus, 110),
                Ui.col("Amenities", r -> String.join(", ", r.getAmenities()), 260),
                Ui.col("Active", r -> r.isActive() ? "Yes" : "No", 70));

        search.textProperty().addListener((o, a, b) -> applyFilter());

        HBox bar = Ui.toolbar(search, Ui.spacer());
        if (canManage) {
            bar.getChildren().addAll(Ui.button("Add room", this::addRoom, "btn-primary"),
                    Ui.button("Edit selected", this::editRoom),
                    Ui.button("Add photo", this::addPhoto),
                    Ui.button("View photos", this::viewPhotos));
        } else {
            bar.getChildren().add(Ui.button("View photos", this::viewPhotos));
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

    private Room selectedRoom() {
        Room room = table.getSelectionModel().getSelectedItem();
        if (room == null) {
            Ui.info("Select a room first");
        }
        return room;
    }

    private static String amenityText(List<String> names) {
        return String.join(", ", names);
    }

    private void addRoom() {
        GridPane g = Ui.form();
        TextField number = new TextField();
        ComboBox<RoomCategory> category = new ComboBox<>(FXCollections.observableArrayList(RoomCategory.values()));
        category.getSelectionModel().select(RoomCategory.STANDARD);
        Spinner<Integer> floor = new Spinner<>(0, 60, 1);
        Spinner<Integer> capacity = new Spinner<>(1, 10, 2);
        TextField price = new TextField("3500");
        TextField beds = new TextField();
        beds.setPromptText("Leave empty for the category default");
        TextField description = new TextField();
        TextField amenities = new TextField();
        amenities.setPromptText("Comma separated, for example: Wi-Fi, Mini bar, Balcony");
        int row = 0;
        g.addRow(row++, new Label("Room number"), number);
        g.addRow(row++, new Label("Category"), category);
        g.addRow(row++, new Label("Floor"), floor);
        g.addRow(row++, new Label("Guests"), capacity);
        g.addRow(row++, new Label("Price per night"), price);
        g.addRow(row++, new Label("Beds"), beds);
        g.addRow(row++, new Label("Amenities"), amenities);
        g.addRow(row, new Label("Description"), description);

        Ui.dialog("Add room", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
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
            List<String> names = List.of(amenities.getText().split(","));
            Ui.async(() -> AppServices.get().rooms.add(num, cat, fl, p, cap, beds.getText(), description.getText(), names),
                    r -> {
                        shell.toast("Room " + r.getRoomNumber() + " added", false);
                        refresh();
                    });
        });
    }

    private void editRoom() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        GridPane g = Ui.form();
        TextField price = new TextField(room.getPricePerNight().toBigDecimal().toPlainString());
        Spinner<Integer> capacity = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 10, room.getCapacity()));
        TextField beds = new TextField(room.getBedConfiguration());
        TextField description = new TextField(room.getDescription() == null ? "" : room.getDescription());
        TextField amenities = new TextField(amenityText(room.getAmenities()));
        amenities.setPromptText("Comma separated, for example: Wi-Fi, Mini bar, Balcony");
        CheckBox active = new CheckBox("Room is in use (uncheck to deactivate)");
        active.setSelected(room.isActive());
        g.addRow(0, new Label("Price per night"), price);
        g.addRow(1, new Label("Guests"), capacity);
        g.addRow(2, new Label("Beds"), beds);
        g.addRow(3, new Label("Description"), description);
        g.addRow(4, new Label("Amenities"), amenities);
        g.add(active, 1, 5);

        Ui.dialog("Edit room " + room.getRoomNumber(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            BigDecimal p;
            try {
                p = new BigDecimal(price.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Price must be a number");
                return;
            }
            List<String> names = List.of(amenities.getText().split(","));
            Ui.async(() -> {
                AppServices.get().rooms.update(room.getId(), p, capacity.getValue(), beds.getText(),
                        description.getText(), active.isSelected(), names);
                return null;
            }, r -> {
                shell.toast("Room " + room.getRoomNumber() + " saved", false);
                refresh();
            });
        });
    }

    private void addPhoto() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose a photo for room " + room.getRoomNumber());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Photos", "*.jpg", "*.jpeg", "*.png"));
        File file = chooser.showOpenDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        Path source = file.toPath();
        Ui.async(() -> AppServices.get().rooms.addPhoto(room.getId(), source, file.getName()), p -> {
            shell.toast("Photo added to room " + room.getRoomNumber(), false);
        });
    }

    private void viewPhotos() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        Ui.async(() -> AppServices.get().rooms.photos(room.getId()), (List<Path> photos) -> {
            if (photos.isEmpty()) {
                Ui.info("Room " + room.getRoomNumber() + " has no photos yet");
                return;
            }
            Path first = photos.get(0);
            try {
                java.awt.Desktop.getDesktop().open(first.toFile());
                shell.toast(photos.size() + " photo(s) for room " + room.getRoomNumber()
                        + ". Opened the first one.", false);
            } catch (Exception e) {
                Ui.info("Photos saved at: " + first.toAbsolutePath());
            }
        });
    }

    private void changeStatus() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        ComboBox<RoomStatus> status = new ComboBox<>(FXCollections.observableArrayList(RoomStatus.values()));
        status.setValue(room.getStatus());
        GridPane g = Ui.form();
        g.addRow(0, new Label("New status"), status);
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
