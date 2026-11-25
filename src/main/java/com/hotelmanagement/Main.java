package com.hotelmanagement;

import com.hotelmanagement.repository.ConnectionManager;
import com.hotelmanagement.security.DemoAccountSeeder;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.thread.MaintenanceScheduler;
import com.hotelmanagement.thread.TaskRunner;
import com.hotelmanagement.ui.LoginScreen;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Application entry point. Start-up runs in three steps, none of which blocks the UI thread:
 *   1. Check the database and set up demo passwords (if placeholders are present).
 *   2. Show the sign-in screen.
 *   3. Start the background maintenance job (no-shows, overdue tasks).
 */
public class Main extends Application {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private final MaintenanceScheduler scheduler = new MaintenanceScheduler();

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        stage.setTitle("Hotel Management System");
        stage.setScene(startupScene("Connecting to the database..."));
        stage.show();

        TaskRunner.run(() -> {
            ConnectionManager.getInstance().isHealthy();
            return new DemoAccountSeeder(AppServices.get().hasher).seedIfNeeded();
        }, seeded -> {
            LOG.info("Demo accounts prepared: " + seeded);
            LoginScreen.show(stage);
            scheduler.start(message -> LOG.info(message));
        }, failure -> {
            LOG.log(Level.SEVERE, "Start-up failed", failure);
            stage.setScene(startupScene("Cannot reach the database. Check MySQL and "
                    + "%USERPROFILE%\\.hotel-management\\db.properties (see database/README.md)."));
        });
    }

    private static Scene startupScene(String message) {
        Label label = new Label(message);
        label.getStyleClass().add("status-label");
        label.setWrapText(true);
        VBox root = new VBox(label);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(32));
        root.getStyleClass().add("login-root");
        Scene scene = new Scene(root, 960, 600);
        scene.getStylesheets().add(Main.class.getResource("/css/app.css").toExternalForm());
        return scene;
    }

    @Override
    public void stop() {
        scheduler.stop();
        TaskRunner.shutdown();
        ConnectionManager.shutdown();
        Platform.exit();
    }
}
