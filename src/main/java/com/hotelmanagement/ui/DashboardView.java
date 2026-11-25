package com.hotelmanagement.ui;

import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.repository.ReportRepository;
import com.hotelmanagement.service.AppServices;
import javafx.geometry.Insets;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.Map;

/**
 * Dashboard: every number and chart comes from a database query, loaded on a worker thread
 * (Phase 1, FR-02; NFR-02).
 */
public final class DashboardView extends VBox {

    private final Shell shell;
    private final FlowPane cards = new FlowPane(14, 14);
    private final BarChart<String, Number> revenueChart;
    private final LineChart<String, Number> occupancyChart;
    private final VBox recent = new VBox(6);
    private final VBox activity = new VBox(6);

    public DashboardView(Shell shell) {
        super(16);
        this.shell = shell;
        setPadding(new Insets(0));

        CategoryAxis monthAxis = new CategoryAxis();
        NumberAxis revenueAxis = new NumberAxis();
        revenueChart = new BarChart<>(monthAxis, revenueAxis);
        revenueChart.setTitle("Monthly revenue (last 6 months)");
        revenueChart.setLegendVisible(false);
        revenueChart.setAnimated(false);

        CategoryAxis dayAxis = new CategoryAxis();
        NumberAxis occAxis = new NumberAxis();
        occAxis.setLabel("Rooms occupied");
        occupancyChart = new LineChart<>(dayAxis, occAxis);
        occupancyChart.setTitle("Occupied rooms (last 7 days)");
        occupancyChart.setLegendVisible(false);
        occupancyChart.setAnimated(false);

        GridPane charts = new GridPane();
        charts.setHgap(16);
        charts.add(revenueChart, 0, 0);
        charts.add(occupancyChart, 1, 0);
        GridPane.setHgrow(revenueChart, javafx.scene.layout.Priority.ALWAYS);
        GridPane.setHgrow(occupancyChart, javafx.scene.layout.Priority.ALWAYS);
        revenueChart.setPrefHeight(300);
        occupancyChart.setPrefHeight(300);

        HBox lists = new HBox(24, section("Recent reservations", recent), section("Recent activity", activity));
        lists.setPadding(new Insets(8, 0, 0, 0));

        getChildren().addAll(Ui.heading("Dashboard"), cards, charts, lists);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().reports.dashboard(), snap -> {
            cards.getChildren().clear();
            Map<RoomStatus, Integer> r = snap.roomCounts();
            VBox lowStock = card("Low-stock items", "—");
            if (AppServices.get().auth.can(com.hotelmanagement.model.Permission.INVENTORY_MANAGE)) {
                Ui.async(() -> AppServices.get().inventory.items(true), items -> {
                    ((Label) lowStock.getChildren().get(1)).setText(String.valueOf(items.size()));
                });
                cards.getChildren().add(lowStock);
            }
            cards.getChildren().addAll(
                    card("Available rooms", String.valueOf(r.getOrDefault(RoomStatus.AVAILABLE, 0))),
                    card("Occupied rooms", String.valueOf(r.getOrDefault(RoomStatus.OCCUPIED, 0))),
                    card("Reserved rooms", String.valueOf(r.getOrDefault(RoomStatus.RESERVED, 0))),
                    card("Cleaning", String.valueOf(r.getOrDefault(RoomStatus.CLEANING, 0))),
                    card("Under maintenance", String.valueOf(r.getOrDefault(RoomStatus.MAINTENANCE, 0))),
                    card("Check-ins today", String.valueOf(snap.checkInsToday())),
                    card("Check-outs today", String.valueOf(snap.checkOutsToday())),
                    card("Revenue this month", snap.revenueThisMonth().format()),
                    card("Pending payments", snap.pendingPayments().format()));

            XYChart.Series<String, Number> rev = new XYChart.Series<>();
            for (ReportRepository.Point p : snap.monthlyRevenue()) {
                rev.getData().add(new XYChart.Data<>(p.label(), p.money().toBigDecimal()));
            }
            revenueChart.getData().setAll(rev);

            XYChart.Series<String, Number> occ = new XYChart.Series<>();
            for (ReportRepository.Point p : snap.occupancyLast7Days()) {
                occ.getData().add(new XYChart.Data<>(p.label(), p.count()));
            }
            occupancyChart.getData().setAll(occ);

            recent.getChildren().setAll(snap.recentReservations().stream().map(Ui::muted).toList());
            activity.getChildren().setAll(snap.recentActivity().stream().map(Ui::muted).toList());
            if (snap.recentReservations().isEmpty()) {
                recent.getChildren().add(Ui.muted("No reservations yet"));
            }
            if (snap.recentActivity().isEmpty()) {
                activity.getChildren().add(Ui.muted("No activity yet"));
            }
        });
    }

    private static VBox card(String title, String value) {
        Label t = new Label(title);
        t.getStyleClass().add("card-title");
        Label v = new Label(value);
        v.getStyleClass().add("card-value");
        VBox box = new VBox(4, t, v);
        box.getStyleClass().add("stat-card");
        box.setPrefWidth(210);
        return box;
    }

    private static VBox section(String title, VBox body) {
        Label t = new Label(title);
        t.getStyleClass().add("section-title");
        VBox box = new VBox(8, t, body);
        box.setPrefWidth(520);
        return box;
    }
}
