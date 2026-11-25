package com.hotelmanagement.ui;

import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.service.AppServices;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;

/** Guest register, profile editing and search (FR-04). */
public final class GuestsView extends VBox {

    private final Shell shell;
    private final TableView<Guest> table = Ui.table();
    private final TextField search = Ui.search("Name, phone, email or ID number");

    public GuestsView(Shell shell) {
        super(12);
        this.shell = shell;
        table.getColumns().addAll(
                Ui.col("Name", Guest::getFullName, 200),
                Ui.col("Phone", Guest::getPhone, 150),
                Ui.col("Email", Guest::getEmail, 200),
                Ui.col("Nationality", Guest::getNationality, 110),
                Ui.col("ID", g -> g.getIdType() == null ? "Not recorded" : g.getIdType() + " " + g.getIdNumber(), 200));

        search.setOnAction(e -> refresh());
        HBox bar = Ui.toolbar(search, Ui.button("Search", this::refresh), Ui.spacer());
        if (AppServices.get().auth.can(Permission.GUEST_MANAGE)) {
            bar.getChildren().addAll(Ui.button("Register guest", this::register, "btn-primary"),
                    Ui.button("Edit selected", this::edit));
        }
        bar.getChildren().add(Ui.button("History and balance", this::history));
        getChildren().addAll(Ui.heading("Guests"), bar, table);
        refresh();
    }

    private void history() {
        Guest selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a guest first");
            return;
        }
        Ui.async(() -> AppServices.get().guests.history(selected.getId()), h -> {
            StringBuilder sb = new StringBuilder();
            sb.append("Outstanding balance: ").append(h.outstanding().format()).append("\n\n");
            if (h.stays().isEmpty()) {
                sb.append("No stays on record.");
            }
            for (var r : h.stays()) {
                sb.append(r.getConfirmationNumber()).append("  ")
                        .append(r.getStay().getStart()).append(" to ").append(r.getStay().getEnd())
                        .append("  ").append(r.getStatus()).append('\n');
            }
            Ui.info(selected.getFullName() + "\n" + sb);
        });
    }

    public void refresh() {
        String text = search.getText();
        Ui.async(() -> AppServices.get().guests.search(text), (List<Guest> list) -> table.getItems().setAll(list));
    }

    private void register() {
        GuestForm form = new GuestForm(null);
        form.dialog().showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> form.save(),
                g -> {
                    shell.toast("Guest " + g.getFullName() + " registered", false);
                    refresh();
                }));
    }

    private void edit() {
        Guest selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a guest first");
            return;
        }
        GuestForm form = new GuestForm(selected);
        form.dialog().showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            form.saveEdit();
            return selected;
        }, g -> {
            shell.toast("Guest " + g.getFullName() + " saved", false);
            refresh();
        }));
    }

    /** Form shared by register and edit. */
    private static final class GuestForm {
        private final Guest existing;
        private final TextField name = new TextField();
        private final TextField phone = new TextField();
        private final TextField email = new TextField();
        private final TextField address = new TextField();
        private final TextField nationality = new TextField();
        private final ComboBox<Guest.IdType> idType = new ComboBox<>(javafx.collections.FXCollections.observableArrayList(Guest.IdType.values()));
        private final TextField idNumber = new TextField();

        GuestForm(Guest existing) {
            this.existing = existing;
            if (existing != null) {
                name.setText(existing.getFullName());
                phone.setText(existing.getPhone());
                email.setText(existing.getEmail());
                address.setText(existing.getAddress());
                nationality.setText(existing.getNationality());
                idType.setValue(existing.getIdType());
                idNumber.setText(existing.getIdNumber());
            }
        }

        javafx.scene.control.Dialog<Boolean> dialog() {
            GridPane g = Ui.form();
            String[] labels = {"Full name *", "Phone *", "Email", "Address", "Nationality", "ID type", "ID number"};
            javafx.scene.Node[] fields = {name, phone, email, address, nationality, idType, idNumber};
            for (int i = 0; i < labels.length; i++) {
                g.addRow(i, new Label(labels[i]), fields[i]);
            }
            g.add(Ui.muted("ID type and number are both required before check-in."), 1, labels.length);
            return Ui.dialog(existing == null ? "Register guest" : "Edit guest", g);
        }

        Guest save() throws Exception {
            Guest g = build();
            return AppServices.get().guests.register(g.getFullName(), g.getPhone(), g.getEmail(), g.getAddress(),
                    g.getNationality(), idType.getValue(), idNumber.getText());
        }

        void saveEdit() throws Exception {
            Guest g = build();
            g.setId(existing.getId());
            AppServices.get().guests.update(g);
        }

        private Guest build() throws Exception {
            Guest g = new Guest(name.getText(), phone.getText());
            g.setEmail(email.getText());
            g.setAddress(address.getText());
            g.setNationality(nationality.getText());
            g.setIdentity(idType.getValue(), idNumber.getText());
            return g;
        }
    }
}
