package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Map;

/** Administration: users and roles, hotel settings, and the audit log (FR-01, FR-13). Tabs are shown by permission. */
public final class AdminView extends VBox {

    /** One settings row shown in the table. */
    public record SettingRow(String key, String value, String description) {
    }

    private final Shell shell;
    private final TableView<User> users = Ui.table();
    private final TableView<SettingRow> settings = Ui.table();
    private final TableView<SystemRepository.AuditRow> audit = Ui.table();

    public AdminView(Shell shell) {
        super(12);
        this.shell = shell;

        users.getColumns().addAll(
                Ui.col("Username", User::getUsername, 130),
                Ui.col("Full name", User::getFullName, 180),
                Ui.col("Role", u -> u.getRole().getDisplayName(), 150),
                Ui.col("Active", u -> u.isActive() ? "Yes" : "No", 70),
                Ui.col("Locked until", u -> u.getLockedUntil() == null ? "" : u.getLockedUntil().toLocalTime().withNano(0), 110),
                Ui.col("Last login", u -> u.getLastLoginAt() == null ? "Never" : u.getLastLoginAt().toLocalDate(), 110));

        settings.getColumns().addAll(
                Ui.col("Setting", SettingRow::key, 200),
                Ui.col("Value", SettingRow::value, 180),
                Ui.col("Description", SettingRow::description, 380));

        audit.getColumns().addAll(
                Ui.col("When", r -> r.at().toLocalDate() + " " + r.at().toLocalTime().withNano(0), 170),
                Ui.col("User", SystemRepository.AuditRow::user, 120),
                Ui.col("Action", SystemRepository.AuditRow::action, 170),
                Ui.col("Entity", r -> r.entityType() + (r.entityId() == null ? "" : " #" + r.entityId()), 150),
                Ui.col("Detail", SystemRepository.AuditRow::detail, 400));

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        var auth = AppServices.get().auth;
        if (auth.can(Permission.USER_MANAGE)) {
            tabs.getTabs().add(usersTab());
        }
        if (auth.can(Permission.USER_MANAGE)) {
            tabs.getTabs().add(rolesTab());
        }
        if (auth.can(Permission.SETTINGS_VIEW)) {
            tabs.getTabs().add(settingsTab());
        }
        if (auth.can(Permission.AUDIT_VIEW)) {
            tabs.getTabs().add(auditTab());
        }
        tabs.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> refresh());
        VBox.setVgrow(tabs, javafx.scene.layout.Priority.ALWAYS);
        getChildren().addAll(Ui.heading("Administration"), tabs);
        refresh();
    }

    public void refresh() {
        if (AppServices.get().auth.can(Permission.USER_MANAGE)) {
            Ui.async(() -> AppServices.get().users.list(), (List<User> rows) -> users.getItems().setAll(rows));
        }
        if (AppServices.get().auth.can(Permission.SETTINGS_VIEW)) {
            Ui.async(() -> AppServices.get().settings.all(), (Map<String, String> map) -> {
                settings.getItems().clear();
                map.forEach((k, v) -> settings.getItems().add(new SettingRow(k, v, "")));
            });
        }
        if (AppServices.get().auth.can(Permission.AUDIT_VIEW)) {
            Ui.async(() -> AppServices.get().audit.recent(300), (List<SystemRepository.AuditRow> rows) ->
                    audit.getItems().setAll(rows));
        }
    }

    private Tab usersTab() {
        VBox box = new VBox(10, Ui.toolbar(
                Ui.button("New user", this::newUser, "btn-primary"),
                Ui.button("Edit selected", this::editUser),
                Ui.button("Reset password", this::resetPassword),
                Ui.button("Unlock", this::unlock), Ui.spacer()), users);
        Tab tab = new Tab("Users and roles", box);
        tab.setClosable(false);
        return tab;
    }

    /** One row of the permission grid: a permission and whether the selected role holds it. */
    public static final class PermRow {
        private final Permission permission;
        private final javafx.beans.property.SimpleBooleanProperty granted;

        PermRow(Permission permission, boolean granted) {
            this.permission = permission;
            this.granted = new javafx.beans.property.SimpleBooleanProperty(granted);
        }

        public String name() {
            return permission.name();
        }

        public javafx.beans.property.SimpleBooleanProperty grantedProperty() {
            return granted;
        }
    }

    private Tab rolesTab() {
        TableView<PermRow> grid = new TableView<>();
        grid.setEditable(true);
        grid.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        javafx.scene.control.TableColumn<PermRow, String> nameCol = new javafx.scene.control.TableColumn<>("Permission");
        nameCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().name()));
        nameCol.setPrefWidth(320);
        javafx.scene.control.TableColumn<PermRow, Boolean> grantCol = new javafx.scene.control.TableColumn<>("Granted");
        grantCol.setCellValueFactory(c -> c.getValue().grantedProperty());
        grantCol.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(grantCol));
        grantCol.setEditable(true);
        grid.getColumns().addAll(nameCol, grantCol);
        grid.setPlaceholder(new Label("Choose a role"));

        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setPromptText("Choose a role");
        role.setOnAction(e -> loadRole(role.getValue(), grid));
        role.setValue(Role.MANAGER);
        loadRole(Role.MANAGER, grid);
        javafx.scene.control.Button save = Ui.button("Save permissions", () -> savePermissions(role.getValue(), grid), "btn-primary");

        VBox box = new VBox(10, Ui.toolbar(new Label("Role"), role, Ui.spacer(), save),
                Ui.muted("Changes apply the next time each user signs in. The administrator must keep user management."),
                grid);
        VBox.setVgrow(grid, javafx.scene.layout.Priority.ALWAYS);
        Tab tab = new Tab("Role permissions", box);
        tab.setClosable(false);
        return tab;
    }

    private void loadRole(Role role, TableView<PermRow> grid) {
        if (role == null) {
            return;
        }
        Ui.async(() -> AppServices.get().roleAdmin.granted(role), (java.util.Set<Permission> granted) -> {
            grid.getItems().setAll(java.util.Arrays.stream(Permission.values())
                    .map(p -> new PermRow(p, granted.contains(p))).toList());
        });
    }

    private void savePermissions(Role role, TableView<PermRow> grid) {
        if (role == null) {
            Ui.info("Choose a role first");
            return;
        }
        java.util.Set<Permission> chosen = java.util.EnumSet.noneOf(Permission.class);
        for (PermRow row : grid.getItems()) {
            if (row.grantedProperty().get()) {
                chosen.add(Permission.valueOf(row.name()));
            }
        }
        if (!Ui.confirm("Save " + chosen.size() + " permissions for " + role.getDisplayName() + "?")) {
            return;
        }
        Ui.async(() -> {
            AppServices.get().roleAdmin.save(role, chosen);
            return null;
        }, x -> shell.toast("Permissions saved for " + role.getDisplayName(), false));
    }

    private Tab settingsTab() {
        VBox box = new VBox(10, Ui.toolbar(Ui.button("Edit selected", this::editSetting, "btn-primary"), Ui.spacer()), settings);
        Tab tab = new Tab("Hotel settings", box);
        tab.setClosable(false);
        return tab;
    }

    private Tab auditTab() {
        VBox box = new VBox(10, Ui.toolbar(Ui.button("Refresh", this::refresh), Ui.spacer()), audit);
        Tab tab = new Tab("Audit log", box);
        tab.setClosable(false);
        return tab;
    }

    private void newUser() {
        TextField username = new TextField();
        TextField fullName = new TextField();
        TextField email = new TextField();
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(Role.RECEPTIONIST);
        PasswordField password = new PasswordField();
        password.setPromptText("At least 8 characters, letters and digits");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Username *"), username);
        g.addRow(1, new Label("Full name *"), fullName);
        g.addRow(2, new Label("Email"), email);
        g.addRow(3, new Label("Role *"), role);
        g.addRow(4, new Label("Initial password *"), password);
        Ui.dialog("New user", g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() ->
                AppServices.get().users.create(username.getText(), fullName.getText(), email.getText(),
                        role.getValue(), password.getText()), id -> {
            shell.toast("User " + username.getText() + " created", false);
            refresh();
        }));
    }

    private User selectedUser() {
        User u = users.getSelectionModel().getSelectedItem();
        if (u == null) {
            Ui.info("Select a user first");
        }
        return u;
    }

    private void editUser() {
        User u = selectedUser();
        if (u == null) {
            return;
        }
        TextField fullName = new TextField(u.getFullName());
        TextField email = new TextField(u.getEmail() == null ? "" : u.getEmail());
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(u.getRole());
        CheckBox active = new CheckBox("Account is active");
        active.setSelected(u.isActive());
        GridPane g = Ui.form();
        g.addRow(0, new Label("Full name"), fullName);
        g.addRow(1, new Label("Email"), email);
        g.addRow(2, new Label("Role"), role);
        g.add(active, 1, 3);
        Ui.dialog("Edit " + u.getUsername(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            AppServices.get().users.updateProfile(u, fullName.getText(), email.getText(), role.getValue(), active.isSelected());
            return null;
        }, x -> {
            shell.toast("User " + u.getUsername() + " saved", false);
            refresh();
        }));
    }

    private void resetPassword() {
        User u = selectedUser();
        if (u == null) {
            return;
        }
        PasswordField password = new PasswordField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("New password"), password);
        Ui.dialog("Reset password for " + u.getUsername(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            AppServices.get().users.resetPassword(u, password.getText());
            return null;
        }, x -> shell.toast("Password reset for " + u.getUsername(), false)));
    }

    private void unlock() {
        User u = selectedUser();
        if (u == null) {
            return;
        }
        Ui.async(() -> {
            AppServices.get().users.unlock(u);
            return null;
        }, x -> {
            shell.toast(u.getUsername() + " unlocked", false);
            refresh();
        });
    }

    private void editSetting() {
        SettingRow row = settings.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select a setting first");
            return;
        }
        TextField value = new TextField(row.value());
        GridPane g = Ui.form();
        g.addRow(0, new Label(row.key()), value);
        Ui.dialog("Edit setting", g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            AppServices.get().settings.save(row.key(), value.getText());
            return null;
        }, x -> {
            shell.toast(row.key() + " saved", false);
            refresh();
        }));
    }
}
