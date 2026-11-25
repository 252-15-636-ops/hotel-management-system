package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.service.AppServices;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Main window after sign-in: sidebar navigation, top bar, content area and toast messages.
 * Navigation items are shown only when the signed-in user holds one of their permissions.
 * The idle timer signs the user out after the configured inactivity period (FR-01).
 */
public final class Shell extends BorderPane {

    /** One sidebar entry: label, any-of permissions, and the screen it opens. */
    private record Nav(String label, List<Permission> anyOf, Function<Shell, Node> factory) {
    }

    private static final List<Nav> NAV = List.of(
            new Nav("Dashboard", List.of(Permission.DASHBOARD_VIEW), DashboardView::new),
            new Nav("Rooms", List.of(Permission.ROOM_VIEW), RoomsView::new),
            new Nav("Guests", List.of(Permission.GUEST_VIEW), GuestsView::new),
            new Nav("Reservations", List.of(Permission.RESERVATION_VIEW), ReservationsView::new),
            new Nav("Billing", List.of(Permission.INVOICE_VIEW), BillingView::new),
            new Nav("Housekeeping", List.of(Permission.HOUSEKEEPING_OWN, Permission.MAINTENANCE_REPORT,
                    Permission.HOUSEKEEPING_MANAGE), HousekeepingView::new),
            new Nav("Restaurant", List.of(Permission.RESTAURANT_ORDER), RestaurantView::new),
            new Nav("Staff", List.of(Permission.STAFF_MANAGE), StaffView::new),
            new Nav("Inventory", List.of(Permission.INVENTORY_MANAGE), InventoryView::new),
            new Nav("Reports", List.of(Permission.REPORT_VIEW), ReportsView::new),
            new Nav("Administration", List.of(Permission.USER_MANAGE, Permission.SETTINGS_VIEW, Permission.AUDIT_VIEW),
                    AdminView::new));

    private final Stage stage;
    private final Session session;
    private final StackPane content = new StackPane();
    private final Label toast = new Label();
    private final Label clock = new Label();
    private final Button themeButton = Ui.button("Dark mode", this::toggleTheme, "btn-ghost");
    private final List<Button> navButtons = new ArrayList<>();
    private Timeline idleWatch;

    public Shell(Stage stage, Session session) {
        this.stage = stage;
        this.session = session;
        getStyleClass().add("shell");
        setTop(buildTopBar());
        setLeft(buildSidebar());
        setCenter(content);
        setBottom(buildToastBar());
        content.setPadding(new Insets(20));
        startClock();
        startIdleWatch();
        openFirstAllowed();
    }

    public Session getSession() {
        return session;
    }

    /** Opens a screen in the content area. */
    public void open(Node view) {
        content.getChildren().setAll(view);
    }

    /** Shows a short message at the bottom of the window. Errors are shown in red. */
    public void toast(String message, boolean error) {
        toast.setText(message);
        toast.getStyleClass().setAll("toast", error ? "toast-error" : "toast-ok");
    }

    public void signOut() {
        if (idleWatch != null) {
            idleWatch.stop();
        }
        AppServices.get().authService.logout();
        LoginScreen.show(stage);
    }

    /** Switches between the light and dark stylesheets for this window. */
    private void toggleTheme() {
        var scene = getScene();
        if (scene == null) {
            return;
        }
        String dark = Shell.class.getResource("/css/dark.css").toExternalForm();
        if (scene.getStylesheets().contains(dark)) {
            scene.getStylesheets().remove(dark);
            themeButton.setText("Dark mode");
        } else {
            scene.getStylesheets().add(dark);
            themeButton.setText("Light mode");
        }
    }

    private HBox buildTopBar() {
        Label title = new Label("Hotel Management System");
        title.getStyleClass().add("brand");
        Label user = new Label(session.getUser().getFullName() + "  ·  " + session.getUser().getRole().getDisplayName());
        user.getStyleClass().add("user-label");
        Button logout = Ui.button("Sign out", this::signOut, "btn-ghost");
        HBox bar = new HBox(16, title, Ui.spacer(), clock, themeButton, user, logout);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(12, 20, 12, 20));
        bar.getStyleClass().add("top-bar");
        return bar;
    }

    private VBox buildSidebar() {
        VBox nav = new VBox(4);
        nav.setPadding(new Insets(16, 12, 16, 12));
        nav.getStyleClass().add("sidebar");
        for (Nav item : NAV) {
            if (item.anyOf().stream().noneMatch(p -> session.getUser().hasPermission(p))) {
                continue;
            }
            Button b = new Button(item.label());
            b.setMaxWidth(Double.MAX_VALUE);
            b.getStyleClass().addAll("btn", "nav-button");
            b.setOnAction(e -> {
                selectNav(b);
                open(item.factory().apply(this));
                AppServices.get().authService.touch();
            });
            navButtons.add(b);
            nav.getChildren().add(b);
        }
        return nav;
    }

    private void selectNav(Button selected) {
        for (Button b : navButtons) {
            b.getStyleClass().remove("nav-active");
        }
        selected.getStyleClass().add("nav-active");
    }

    private HBox buildToastBar() {
        toast.getStyleClass().add("toast");
        HBox bar = new HBox(toast);
        bar.setPadding(new Insets(8, 20, 8, 20));
        bar.getStyleClass().add("status-bar");
        return bar;
    }

    private void openFirstAllowed() {
        if (!navButtons.isEmpty()) {
            navButtons.get(0).fire();
        } else {
            open(Ui.muted("Your role has no screens yet. Ask the administrator."));
        }
    }

    private void startClock() {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm");
        clock.setText(LocalDateTime.now().format(fmt));
        Timeline t = new Timeline(new KeyFrame(Duration.seconds(30),
                e -> clock.setText(LocalDateTime.now().format(fmt))));
        t.setCycleCount(Timeline.INDEFINITE);
        t.play();
    }

    /** Checks every 30 seconds whether the session has been idle for too long. */
    private void startIdleWatch() {
        idleWatch = new Timeline(new KeyFrame(Duration.seconds(30), e -> {
            int minutes = sessionMinutes();
            if (AppServices.get().authService.isSessionExpired(minutes)) {
                toast("Signed out after " + minutes + " minutes of inactivity", true);
                signOut();
            }
        }));
        idleWatch.setCycleCount(Timeline.INDEFINITE);
        idleWatch.play();
        setOnMouseMoved(e -> AppServices.get().authService.touch());
        setOnKeyPressed(e -> AppServices.get().authService.touch());
    }

    /** Idle timeout in minutes. Matches the auth.session_minutes default in 02_reference_data.sql. */
    private int sessionMinutes() {
        return 30;
    }
}
