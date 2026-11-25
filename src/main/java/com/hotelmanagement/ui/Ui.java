package com.hotelmanagement.ui;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.thread.TaskRunner;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

/** Small helpers shared by every screen: alerts, buttons, tables, dialogs and background calls. */
public final class Ui {

    private Ui() {
    }

    public static void error(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.setHeaderText("Something needs your attention");
        alert.showAndWait();
    }

    public static void info(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    /** Confirmation dialog for destructive or financial actions (UI requirement: confirmation dialogs). */
    public static boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        alert.setHeaderText("Please confirm");
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.YES;
    }

    public static Button button(String text, Runnable action, String... styles) {
        Button b = new Button(text);
        b.setOnAction(e -> action.run());
        b.getStyleClass().add("btn");
        for (String s : styles) {
            b.getStyleClass().add(s);
        }
        return b;
    }

    public static Label heading(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("page-title");
        return l;
    }

    public static Label muted(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("muted");
        l.setWrapText(true);
        return l;
    }

    public static TextField search(String prompt) {
        TextField f = new TextField();
        f.setPromptText(prompt);
        f.setPrefWidth(260);
        return f;
    }

    public static HBox toolbar(javafx.scene.Node... nodes) {
        HBox box = new HBox(10, nodes);
        box.setPadding(new Insets(0, 0, 12, 0));
        box.getStyleClass().add("toolbar");
        return box;
    }

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    public static <T> TableView<T> table() {
        TableView<T> t = new TableView<>();
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        t.setPlaceholder(new Label("No records to show"));
        VBox.setVgrow(t, Priority.ALWAYS);
        return t;
    }

    /** A text column. The function returns any value; null shows as an empty cell. */
    public static <T> TableColumn<T, String> col(String title, Function<T, ?> value, double width) {
        TableColumn<T, String> c = new TableColumn<>(title);
        c.setCellValueFactory(cell -> new SimpleStringProperty(text(value.apply(cell.getValue()))));
        c.setPrefWidth(width);
        return c;
    }

    /** A dialog with OK and Cancel. The content grid is filled by the caller. */
    public static Dialog<Boolean> dialog(String title, GridPane content) {
        Dialog<Boolean> d = new Dialog<>();
        d.setTitle(title);
        d.setHeaderText(null);
        d.getDialogPane().setContent(content);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        d.setResultConverter(bt -> bt == ButtonType.OK);
        d.getDialogPane().getStylesheets().add(Ui.class.getResource("/css/app.css").toExternalForm());
        return d;
    }

    public static GridPane form() {
        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(10);
        g.setPadding(new Insets(16));
        return g;
    }

    /**
     * Runs slow work off the FX thread. Success and failure are both delivered on the FX thread.
     * Domain errors show their message; anything else shows a generic message and is logged.
     */
    public static <T> void async(Callable<T> work, Consumer<T> onSuccess) {
        TaskRunner.run(work, onSuccess, Ui::showFailure);
    }

    public static void showFailure(Throwable t) {
        if (t instanceof HotelException h) {
            error(h.userMessage());
        } else {
            java.util.logging.Logger.getLogger("hms").log(java.util.logging.Level.SEVERE, "Unexpected failure", t);
            error("Something went wrong. The details were written to the log.");
        }
    }

    public static String money(com.hotelmanagement.model.value.Money m) {
        return m == null ? "" : m.format();
    }

    public static String text(Object o) {
        return o == null ? "" : o.toString();
    }
}
