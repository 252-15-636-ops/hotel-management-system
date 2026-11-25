package com.hotelmanagement.ui;

import com.hotelmanagement.repository.StaffRepository.EmployeeRow;
import com.hotelmanagement.repository.StaffRepository.LeaveRow;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Employees, attendance, leave decisions and performance records (FR-10). */
public final class StaffView extends VBox {

    private final Shell shell;
    private final TableView<EmployeeRow> staff = Ui.table();
    private final TableView<LeaveRow> leaves = Ui.table();

    public StaffView(Shell shell) {
        super(12);
        this.shell = shell;

        staff.getColumns().addAll(
                Ui.col("Name", EmployeeRow::name, 200),
                Ui.col("Department", EmployeeRow::department, 160),
                Ui.col("Designation", EmployeeRow::designation, 180),
                Ui.col("Salary / month", r -> r.salary() == null ? "Restricted" : r.salary().format(), 130),
                Ui.col("Joined", EmployeeRow::joinedOn, 110),
                Ui.col("Status", EmployeeRow::status, 100));
        staff.setPrefHeight(260);

        leaves.getColumns().addAll(
                Ui.col("Employee", LeaveRow::employee, 200),
                Ui.col("Type", LeaveRow::type, 100),
                Ui.col("From", LeaveRow::start, 110),
                Ui.col("To", LeaveRow::end, 110),
                Ui.col("Status", LeaveRow::status, 110),
                Ui.col("Reason", LeaveRow::reason, 240));

        HBox staffBar = Ui.toolbar(Ui.spacer(),
                Ui.button("Add employee", this::addEmployee, "btn-primary"),
                Ui.button("Mark today's attendance", this::attendance),
                Ui.button("Request leave", this::requestLeave),
                Ui.button("Record performance", this::performance));
        HBox leaveBar = Ui.toolbar(Ui.spacer(),
                Ui.button("Approve leave", () -> decide(true)),
                Ui.button("Reject leave", () -> decide(false), "btn-danger"));

        getChildren().addAll(Ui.heading("Staff"), staffBar, staff, Ui.muted("Leave requests"), leaveBar, leaves);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().staff.employees(), (List<EmployeeRow> rows) -> staff.getItems().setAll(rows));
        Ui.async(() -> AppServices.get().staff.leaves(null), (List<LeaveRow> rows) -> leaves.getItems().setAll(rows));
    }

    private void addEmployee() {
        Ui.async(() -> AppServices.get().staff.departments(), (List<String> depts) -> {
            TextField name = new TextField();
            TextField designation = new TextField();
            ComboBox<String> dept = new ComboBox<>(FXCollections.observableArrayList(depts));
            dept.setValue(depts.isEmpty() ? null : depts.get(0));
            TextField salary = new TextField("0");
            GridPane g = Ui.form();
            g.addRow(0, new Label("Full name *"), name);
            g.addRow(1, new Label("Designation *"), designation);
            g.addRow(2, new Label("Department"), dept);
            g.addRow(3, new Label("Monthly salary"), salary);
            Ui.dialog("Add employee", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                BigDecimal amount;
                try {
                    amount = new BigDecimal(salary.getText().trim());
                } catch (NumberFormatException e) {
                    Ui.error("Salary must be a number");
                    return;
                }
                Ui.async(() -> AppServices.get().staff.addEmployee(name.getText(), designation.getText(),
                        dept.getValue(), amount, LocalDate.now()), id -> {
                    shell.toast("Employee added", false);
                    refresh();
                });
            });
        });
    }

    private void attendance() {
        EmployeeRow e = staff.getSelectionModel().getSelectedItem();
        if (e == null) {
            Ui.info("Select an employee first");
            return;
        }
        ComboBox<String> status = new ComboBox<>(FXCollections.observableArrayList("PRESENT", "LATE", "ABSENT", "ON_LEAVE"));
        status.setValue("PRESENT");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Status for today"), status);
        Ui.dialog("Attendance: " + e.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            String value = status.getValue();
            Ui.async(() -> {
                AppServices.get().staff.markAttendance(e.id(), value);
                return value;
            }, v -> shell.toast(e.name() + " marked " + v, false));
        });
    }

    private void requestLeave() {
        EmployeeRow e = staff.getSelectionModel().getSelectedItem();
        if (e == null) {
            Ui.info("Select an employee first");
            return;
        }
        ComboBox<String> type = new ComboBox<>(FXCollections.observableArrayList("ANNUAL", "SICK", "CASUAL", "UNPAID"));
        type.setValue("CASUAL");
        javafx.scene.control.DatePicker from = new javafx.scene.control.DatePicker(LocalDate.now().plusDays(1));
        javafx.scene.control.DatePicker to = new javafx.scene.control.DatePicker(LocalDate.now().plusDays(1));
        TextField reason = new TextField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("Type"), type);
        g.addRow(1, new Label("From"), from);
        g.addRow(2, new Label("To"), to);
        g.addRow(3, new Label("Reason"), reason);
        Ui.dialog("Leave request for " + e.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            if (from.getValue() == null || to.getValue() == null) {
                Ui.error("Choose both dates");
                return;
            }
            Ui.async(() -> AppServices.get().staff.requestLeave(e.id(), type.getValue(), from.getValue(),
                    to.getValue(), reason.getText()), id -> {
                shell.toast("Leave requested", false);
                refresh();
            });
        });
    }

    private void performance() {
        EmployeeRow e = staff.getSelectionModel().getSelectedItem();
        if (e == null) {
            Ui.info("Select an employee first");
            return;
        }
        TextField score = new TextField("80");
        TextField comment = new TextField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("Score (0 to 100)"), score);
        g.addRow(1, new Label("Comment"), comment);
        Ui.dialog("Performance: " + e.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            double value;
            try {
                value = Double.parseDouble(score.getText().trim());
            } catch (NumberFormatException ex) {
                Ui.error("Score must be a number");
                return;
            }
            LocalDate end = LocalDate.now();
            Ui.async(() -> {
                AppServices.get().staff.recordPerformance(e.id(), end.minusMonths(3), end, value, comment.getText());
                return null;
            }, x -> shell.toast("Performance recorded for the last three months", false));
        });
    }

    private void decide(boolean approve) {
        LeaveRow row = leaves.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select a leave request first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().staff.decideLeave(row.id(), approve);
            return row.id();
        }, x -> {
            shell.toast("Leave " + (approve ? "approved" : "rejected"), false);
            refresh();
        });
    }
}
