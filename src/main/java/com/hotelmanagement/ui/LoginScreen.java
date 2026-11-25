package com.hotelmanagement.ui;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.thread.TaskRunner;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * Sign-in screen (FR-01). The password check runs on a worker thread (ADR-0001). Refusals such as
 * a wrong password or a locked account appear inline; other failures use the standard dialog.
 */
public final class LoginScreen {

    private LoginScreen() {
    }

    public static void show(Stage stage) {
        Label title = new Label("Hotel Management System");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Sign in to continue");
        subtitle.getStyleClass().add("muted");

        TextField user = new TextField();
        user.setPromptText("Username");
        PasswordField pass = new PasswordField();
        pass.setPromptText("Password");
        Label error = new Label();
        error.getStyleClass().add("status-error");
        error.setWrapText(true);

        Button login = new Button("Sign in");
        login.getStyleClass().addAll("btn", "btn-primary");
        login.setMaxWidth(Double.MAX_VALUE);
        login.setDefaultButton(true);

        Runnable attempt = () -> {
            error.setText("");
            login.setDisable(true);
            String u = user.getText();
            String p = pass.getText();
            TaskRunner.run(() -> AppServices.get().authService.login(u, p),
                    (Session session) -> {
                        pass.clear();
                        Shell shell = new Shell(stage, session);
                        Scene scene = new Scene(shell, 1280, 800);
                        scene.getStylesheets().add(LoginScreen.class.getResource("/css/app.css").toExternalForm());
                        stage.setScene(scene);
                        stage.setTitle("Hotel Management System - " + session.getUser().getFullName());
                    },
                    failure -> {
                        login.setDisable(false);
                        if (failure instanceof HotelException h) {
                            error.setText(h.userMessage());
                            pass.clear();
                            pass.requestFocus();
                        } else {
                            Ui.showFailure(failure);
                        }
                    });
        };
        login.setOnAction(e -> attempt.run());
        user.setOnAction(e -> pass.requestFocus());
        pass.setOnAction(e -> attempt.run());

        VBox card = new VBox(12, title, subtitle, user, pass, login, error);
        card.setPadding(new Insets(32));
        card.setMaxWidth(380);
        card.getStyleClass().add("login-card");

        VBox root = new VBox(card);
        root.setAlignment(Pos.CENTER);
        root.getStyleClass().add("login-root");

        Scene scene = new Scene(root, 1280, 800);
        scene.getStylesheets().add(LoginScreen.class.getResource("/css/app.css").toExternalForm());
        stage.setTitle("Hotel Management System - Sign in");
        stage.setScene(scene);
        stage.show();
        user.requestFocus();
    }
}
