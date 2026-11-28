package com.hotelmanagement.ui;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.thread.TaskRunner;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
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

        // Show/hide password: a plain text field kept in step with the password field.
        TextField passVisible = new TextField();
        passVisible.setPromptText("Password");
        passVisible.setManaged(false);
        passVisible.setVisible(false);
        passVisible.setOnAction(e -> attempt.run());
        Bindings.bindBidirectional(pass.textProperty(), passVisible.textProperty());
        pass.setStyle("-fx-padding: 6 44 6 8;");
        passVisible.setStyle("-fx-padding: 6 44 6 8;");

        SVGPath eye = new SVGPath();
        eye.setContent("M12 5C7 5 2.73 8.11 1 12c1.73 3.89 6 7 11 7s9.27-3.11 11-7c-1.73-3.89-6-7-11-7zm0 11a4 4 0 1 1 0-8 4 4 0 0 1 0 8zm0-6.4a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z");
        eye.getStyleClass().add("eye-icon");
        ToggleButton reveal = new ToggleButton();
        reveal.setGraphic(eye);
        reveal.getStyleClass().add("reveal-button");
        Tooltip tip = new Tooltip("Show password");
        reveal.setTooltip(tip);
        reveal.selectedProperty().addListener((o, was, show) -> {
            pass.setVisible(!show);
            pass.setManaged(!show);
            passVisible.setVisible(show);
            passVisible.setManaged(show);
            tip.setText(show ? "Hide password" : "Show password");
            (show ? passVisible : pass).requestFocus();
        });
        StackPane passRow = new StackPane(pass, passVisible, reveal);
        StackPane.setAlignment(reveal, Pos.CENTER_RIGHT);
        StackPane.setMargin(reveal, new Insets(0, 4, 0, 0));

        VBox card = new VBox(12, title, subtitle, user, passRow, login, error);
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
