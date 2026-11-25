package com.hotelmanagement;

import com.hotelmanagement.repository.ConnectionManager;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * Application entry point. Phase 4: an empty window with a database health check.
 * The health check runs in a JavaFX Task so the window opens immediately and the
 * UI thread is never blocked by a network call (ADR-0001).
 */
public class Main extends Application {

    private Label statusLabel;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        statusLabel = new Label("Checking database connection...");
        statusLabel.getStyleClass().add("status-label");

        Label title = new Label("Hotel Management System");
        title.getStyleClass().add("title-label");

        VBox root = new VBox(16, title, statusLabel);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(32));

        Scene scene = new Scene(root, 960, 600);
        scene.getStylesheets().add(getClass().getResource("/css/app.css").toExternalForm());

        stage.setTitle("Hotel Management System");
        stage.setScene(scene);
        stage.show();

        checkDatabaseInBackground();
    }

    private void checkDatabaseInBackground() {
        Task<Boolean> healthCheck = new Task<>() {
            @Override
            protected Boolean call() throws Exception {
                return ConnectionManager.getInstance().isHealthy();
            }
        };

        healthCheck.setOnSucceeded(e -> {
            boolean ok = healthCheck.getValue();
            statusLabel.setText(ok ? "Database: connected" : "Database: not reachable. See database/README.md");
            statusLabel.getStyleClass().setAll("status-label", ok ? "status-ok" : "status-error");
        });

        healthCheck.setOnFailed(e -> {
            statusLabel.setText("Database: " + healthCheck.getException().getMessage());
            statusLabel.getStyleClass().setAll("status-label", "status-error");
        });

        Thread worker = new Thread(healthCheck, "db-health-check");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public void stop() {
        ConnectionManager.shutdown();
        Platform.exit();
    }
}
