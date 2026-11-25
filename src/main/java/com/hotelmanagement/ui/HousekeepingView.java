package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.MaintenanceRequest;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.repository.HousekeepingRepository.MaintenanceRow;
import com.hotelmanagement.repository.HousekeepingRepository.TaskRow;
import com.hotelmanagement.repository.StaffRepository.EmployeeRow;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.util.List;

/** Cleaning tasks, room readiness and maintenance requests (FR-08). */
public final class HousekeepingView extends VBox {

    private final Shell shell;
    private final TableView<TaskRow> tasks = Ui.table();
    private final TableView<MaintenanceRow> faults = Ui.table();
    private final ComboBox<String> statusFilter = new ComboBox<>(FXCollections.observableArrayList("PENDING", "IN_PROGRESS", "DONE"));

    public HousekeepingView(Shell shell) {
        super(12);
        this.shell = shell;
        statusFilter.setPromptText("Open tasks");
        statusFilter.setOnAction(e -> refresh());

        tasks.getColumns().addAll(
                Ui.col("Room", TaskRow::roomNumber, 80),
                Ui.col("Task", TaskRow::taskType, 110),
                Ui.col("Status", TaskRow::status, 110),
                Ui.col("Assigned to", TaskRow::assignedTo, 170),
                Ui.col("Date", TaskRow::scheduledDate, 110),
                Ui.col("Notes", TaskRow::notes, 220));

        faults.getColumns().addAll(
                Ui.col("Room", MaintenanceRow::roomNumber, 80),
                Ui.col("Priority", MaintenanceRow::priority, 100),
                Ui.col("Status", MaintenanceRow::status, 110),
                Ui.col("Problem", MaintenanceRow::description, 380),
                Ui.col("Reported", r -> r.createdAt().toLocalDate(), 110));
        faults.setPrefHeight(220);

        HBox taskBar = Ui.toolbar(new Label("Show"), statusFilter, Ui.spacer(),
                Ui.button("Start", this::start),
                Ui.button("Mark done", this::complete, "btn-primary"));
        if (AppServices.get().auth.can(Permission.HOUSEKEEPING_MANAGE)) {
            taskBar.getChildren().addAll(Ui.button("New task", this::newTask), Ui.button("Assign", this::assign));
        }
        HBox faultBar = Ui.toolbar(Ui.spacer());
        if (AppServices.get().auth.can(Permission.MAINTENANCE_REPORT)) {
            faultBar.getChildren().add(Ui.button("Report fault", this::reportFault, "btn-danger"));
        }
        if (AppServices.get().auth.can(Permission.MAINTENANCE_MANAGE)) {
            faultBar.getChildren().add(Ui.button("Mark resolved", this::resolve));
        }

        getChildren().addAll(Ui.heading("Housekeeping"), taskBar, tasks, Ui.muted("Maintenance requests"), faultBar, faults);
        refresh();
    }

    public void refresh() {
        String status = statusFilter.getValue();
        Ui.async(() -> AppServices.get().housekeeping.tasks(status), (List<TaskRow> rows) -> tasks.getItems().setAll(rows));
        if (AppServices.get().auth.can(Permission.MAINTENANCE_REPORT)) {
            Ui.async(() -> AppServices.get().housekeeping.maintenance(true),
                    (List<MaintenanceRow> rows) -> faults.getItems().setAll(rows));
        }
    }

    private Long selectedTaskId() {
        TaskRow t = tasks.getSelectionModel().getSelectedItem();
        if (t == null) {
            Ui.info("Select a task first");
            return null;
        }
        return t.id();
    }

    private void start() {
        Long id = selectedTaskId();
        if (id != null) {
            Ui.async(() -> {
                AppServices.get().housekeeping.start(id);
                return id;
            }, x -> {
                shell.toast("Task started", false);
                refresh();
            });
        }
    }

    private void complete() {
        Long id = selectedTaskId();
        if (id != null) {
            Ui.async(() -> {
                AppServices.get().housekeeping.complete(id);
                return id;
            }, x -> {
                shell.toast("Task done. Room status updated.", false);
                refresh();
            });
        }
    }

    private void newTask() {
        Ui.async(() -> AppServices.get().rooms.list(false), (List<Room> rooms) -> {
            ComboBox<Room> room = new ComboBox<>(FXCollections.observableArrayList(rooms));
            ComboBox<HousekeepingTask.Type> type = new ComboBox<>(FXCollections.observableArrayList(HousekeepingTask.Type.values()));
            type.setValue(HousekeepingTask.Type.CLEANING);
            TextField notes = new TextField();
            GridPane g = Ui.form();
            g.addRow(0, new Label("Room"), room);
            g.addRow(1, new Label("Type"), type);
            g.addRow(2, new Label("Notes"), notes);
            Ui.dialog("New housekeeping task", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                if (room.getValue() == null) {
                    Ui.error("Choose a room");
                    return;
                }
                long roomId = room.getValue().getId();
                Ui.async(() -> AppServices.get().housekeeping.createTask(roomId, type.getValue(), LocalDate.now(), null,
                        notes.getText()), id -> {
                    shell.toast("Task created", false);
                    refresh();
                });
            });
        });
    }

    private void assign() {
        Long taskId = selectedTaskId();
        if (taskId == null) {
            return;
        }
        Ui.async(() -> AppServices.get().staff.employees(), (List<EmployeeRow> staff) -> {
            ComboBox<EmployeeRow> who = new ComboBox<>(FXCollections.observableArrayList(staff));
            GridPane g = Ui.form();
            g.addRow(0, new Label("Staff member"), who);
            Ui.dialog("Assign task", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                if (who.getValue() == null) {
                    return;
                }
                long employeeId = who.getValue().id();
                Ui.async(() -> {
                    AppServices.get().housekeeping.assign(taskId, employeeId);
                    return taskId;
                }, x -> {
                    shell.toast("Task assigned", false);
                    refresh();
                });
            });
        });
    }

    private void reportFault() {
        Ui.async(() -> AppServices.get().rooms.list(false), (List<Room> rooms) -> {
            ComboBox<Room> room = new ComboBox<>(FXCollections.observableArrayList(rooms));
            ComboBox<MaintenanceRequest.Priority> priority = new ComboBox<>(FXCollections.observableArrayList(MaintenanceRequest.Priority.values()));
            priority.setValue(MaintenanceRequest.Priority.MEDIUM);
            TextField description = new TextField();
            description.setPromptText("What is wrong?");
            GridPane g = Ui.form();
            g.addRow(0, new Label("Room"), room);
            g.addRow(1, new Label("Priority"), priority);
            g.addRow(2, new Label("Problem *"), description);
            g.add(Ui.muted("URGENT takes the room out of service immediately."), 1, 3);
            Ui.dialog("Report a fault", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                if (room.getValue() == null) {
                    Ui.error("Choose a room");
                    return;
                }
                long roomId = room.getValue().getId();
                String text = description.getText();
                MaintenanceRequest.Priority p = priority.getValue();
                Ui.async(() -> AppServices.get().housekeeping.reportMaintenance(roomId, p, text), id -> {
                    shell.toast("Fault reported", false);
                    refresh();
                });
            });
        });
    }

    private void resolve() {
        MaintenanceRow row = faults.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select a maintenance request first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().housekeeping.resolveMaintenance(row.id());
            return row.id();
        }, x -> {
            shell.toast("Request resolved", false);
            refresh();
        });
    }
}
