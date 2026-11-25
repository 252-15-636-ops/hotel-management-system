package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Availability search, booking, and the stay lifecycle: check-in, check-out, cancellation and date changes.
 * Booking goes through ReservationService, which locks rooms and rejects overlaps (ADR-0002).
 */
public final class ReservationsView extends VBox {

    private final Shell shell;
    private final DatePicker arrive = new DatePicker(LocalDate.now());
    private final DatePicker depart = new DatePicker(LocalDate.now().plusDays(1));
    private final ComboBox<RoomCategory> category = new ComboBox<>(FXCollections.observableArrayList(RoomCategory.values()));
    private final Spinner<Integer> guests = new Spinner<>(1, 10, 2);
    private final TableView<Room> available = Ui.table();
    private final TableView<ReservationRepository.Summary> reservations = Ui.table();
    private final TextField search = Ui.search("Confirmation or guest name");
    private final ComboBox<ReservationStatus> statusFilter = new ComboBox<>();

    public ReservationsView(Shell shell) {
        super(12);
        this.shell = shell;
        category.setPromptText("Any category");
        statusFilter.getItems().setAll(ReservationStatus.values());
        statusFilter.setPromptText("All statuses");
        statusFilter.setOnAction(e -> refresh());
        search.setOnAction(e -> refresh());

        available.getColumns().addAll(
                Ui.col("Room", Room::getRoomNumber, 80),
                Ui.col("Category", r -> r.getCategory().getDisplayName(), 140),
                Ui.col("Guests", Room::getCapacity, 70),
                Ui.col("Price / night", r -> r.getPricePerNight().format(), 110));
        available.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        available.setPrefHeight(180);

        reservations.getColumns().addAll(
                Ui.col("Confirmation", ReservationRepository.Summary::confirmationNumber, 170),
                Ui.col("Guest", ReservationRepository.Summary::guestName, 180),
                Ui.col("Rooms", ReservationRepository.Summary::rooms, 110),
                Ui.col("Check-in", ReservationRepository.Summary::checkIn, 100),
                Ui.col("Check-out", ReservationRepository.Summary::checkOut, 100),
                Ui.col("Status", ReservationRepository.Summary::status, 110));

        HBox search1 = Ui.toolbar(new Label("Arrive"), arrive, new Label("Depart"), depart,
                category, new Label("Guests"), guests, Ui.button("Find rooms", this::findRooms, "btn-primary"));
        HBox book = Ui.toolbar(Ui.button("Book selected rooms", this::book, "btn-primary"), Ui.spacer());
        HBox actions = Ui.toolbar(search, statusFilter, Ui.button("Search", this::refresh), Ui.spacer());
        if (AppServices.get().auth.can(Permission.RESERVATION_MANAGE)) {
            actions.getChildren().addAll(Ui.button("Check in", this::checkIn),
                    Ui.button("Check out", this::checkOut),
                    Ui.button("Change dates", this::changeDates),
                    Ui.button("Cancel booking", this::cancel, "btn-danger"));
        }
        getChildren().addAll(Ui.heading("Reservations"), search1, available, book,
                Ui.muted("Existing bookings"), actions, reservations);
        refresh();
    }

    public void refresh() {
        String text = search.getText();
        ReservationStatus status = statusFilter.getValue();
        Ui.async(() -> AppServices.get().reservations.list(status, text),
                (List<ReservationRepository.Summary> list) -> reservations.getItems().setAll(list));
    }

    private void findRooms() {
        LocalDate in = arrive.getValue();
        LocalDate out = depart.getValue();
        if (in == null || out == null) {
            Ui.info("Choose arrival and departure dates");
            return;
        }
        int party = guests.getValue();
        RoomCategory cat = category.getValue();
        Ui.async(() -> AppServices.get().rooms.searchAvailable(new DateRange(in, out), cat, party),
                (List<Room> rooms) -> {
                    available.getItems().setAll(rooms);
                    if (rooms.isEmpty()) {
                        shell.toast("No rooms are free for those dates", true);
                    } else {
                        shell.toast(rooms.size() + " room(s) free. Select rooms and click Book.", false);
                    }
                });
    }

    private void book() {
        List<Room> chosen = List.copyOf(available.getSelectionModel().getSelectedItems());
        if (chosen.isEmpty()) {
            Ui.info("Select one or more rooms from the list above");
            return;
        }
        LocalDate in = arrive.getValue();
        LocalDate out = depart.getValue();
        int party = guests.getValue();
        DateRange stay;
        try {
            stay = new DateRange(in, out);
        } catch (com.hotelmanagement.exception.ValidationException e) {
            Ui.error(e.getMessage());
            return;
        }

        ComboBox<Guest> guest = new ComboBox<>();
        guest.setPrefWidth(340);
        TextField guestSearch = Ui.search("Find guest by name, phone or ID");
        guestSearch.setPrefWidth(340);
        Ui.async(() -> AppServices.get().guests.search(""), (List<Guest> list) -> guest.getItems().setAll(list));
        guestSearch.setOnAction(e -> Ui.async(() -> AppServices.get().guests.search(guestSearch.getText()),
                (List<Guest> list) -> guest.getItems().setAll(list)));

        ComboBox<Reservation.DiscountType> discountType = new ComboBox<>(FXCollections.observableArrayList(Reservation.DiscountType.values()));
        discountType.setValue(Reservation.DiscountType.NONE);
        TextField discountValue = new TextField("0");
        TextArea requests = new TextArea();
        requests.setPrefRowCount(2);

        GridPane g = Ui.form();
        g.addRow(0, new Label("Guest"), guest);
        g.addRow(1, new Label("Find guest"), guestSearch);
        g.addRow(2, new Label("Discount"), discountType);
        g.addRow(3, new Label("Discount value"), discountValue);
        g.addRow(4, new Label("Special requests"), requests);
        g.add(Ui.muted(chosen.size() + " room(s), " + in + " to " + out + ". The rate is locked when you confirm."), 1, 5);

        Dialog<Boolean> dialog = Ui.dialog("Confirm booking", g);
        dialog.showAndWait().filter(ok -> ok).ifPresent(ok -> {
            Guest selected = guest.getValue();
            if (selected == null) {
                Ui.error("Choose a guest. Register the guest first if needed.");
                return;
            }
            BigDecimal discount;
            try {
                discount = new BigDecimal(discountValue.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Discount must be a number");
                return;
            }
            List<Long> ids = chosen.stream().map(Room::getId).toList();
            BookingRequest req = new BookingRequest(selected.getId(), stay, ids, party, 0,
                    discountType.getValue(), discount, requests.getText());
            Ui.async(() -> AppServices.get().reservations.book(req), r -> {
                shell.toast("Booked. Confirmation " + r.getConfirmationNumber(), false);
                available.getItems().clear();
                refresh();
            });
        });
    }

    private Optional<Long> selectedId() {
        ReservationRepository.Summary s = reservations.getSelectionModel().getSelectedItem();
        if (s == null) {
            Ui.info("Select a booking in the list first");
            return Optional.empty();
        }
        return Optional.of(s.id());
    }

    private void checkIn() {
        selectedId().ifPresent(id -> Ui.async(() -> {
            AppServices.get().frontDesk.checkIn(id);
            return id;
        }, x -> {
            shell.toast("Guest checked in. Rooms are now occupied.", false);
            refresh();
        }));
    }

    private void checkOut() {
        selectedId().ifPresent(id -> {
            if (!Ui.confirm("Check out this guest? Rooms will move to cleaning and the bill will be finalised.")) {
                return;
            }
            Ui.async(() -> AppServices.get().frontDesk.checkOut(id), (Invoice inv) -> {
                String msg = inv.balanceDue().isZero()
                        ? "Checked out. Bill " + inv.getInvoiceNumber() + " is settled."
                        : "Checked out. Bill " + inv.getInvoiceNumber() + " has a balance of " + inv.balanceDue().format()
                        + ". Collect it under Billing.";
                shell.toast(msg, false);
                refresh();
            });
        });
    }

    private void changeDates() {
        selectedId().ifPresent(id -> {
            DatePicker newIn = new DatePicker(LocalDate.now());
            DatePicker newOut = new DatePicker(LocalDate.now().plusDays(1));
            GridPane g = Ui.form();
            g.addRow(0, new Label("New check-in"), newIn);
            g.addRow(1, new Label("New check-out"), newOut);
            Ui.dialog("Change dates", g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
                AppServices.get().reservations.changeDates(id, new DateRange(newIn.getValue(), newOut.getValue()));
                return id;
            }, x -> {
                shell.toast("Dates changed", false);
                refresh();
            }));
        });
    }

    private void cancel() {
        selectedId().ifPresent(id -> {
            TextInputDialog why = new TextInputDialog();
            why.setTitle("Cancel booking");
            why.setHeaderText("Reason for cancelling (required)");
            why.setContentText("Reason:");
            why.showAndWait().map(String::trim).filter(s -> !s.isEmpty()).ifPresent(reason ->
                    Ui.async(() -> {
                        AppServices.get().reservations.cancel(id, reason);
                        return id;
                    }, x -> {
                        shell.toast("Booking cancelled", false);
                        refresh();
                    }));
        });
    }
}
