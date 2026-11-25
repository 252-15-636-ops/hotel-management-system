package com.hotelmanagement.ui;

import com.hotelmanagement.report.ReportTable;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.service.ReportService;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TableColumn;
import javafx.stage.FileChooser;

import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * Reports with date filters, shown on screen and exported to CSV or PDF (FR-12).
 * Generation runs on a worker thread, so a long report does not freeze the window (ADR-0001).
 */
public final class ReportsView extends VBox {

    private final Shell shell;
    private final ComboBox<ReportService.Kind> kind = new ComboBox<>(FXCollections.observableArrayList(ReportService.Kind.values()));
    private final DatePicker from = new DatePicker(LocalDate.now().withDayOfMonth(1));
    private final DatePicker to = new DatePicker(LocalDate.now());
    private final TableView<List<String>> table = Ui.table();
    private final Label summary = new Label();
    private ReportTable current;

    public ReportsView(Shell shell) {
        super(12);
        this.shell = shell;
        kind.setValue(ReportService.Kind.REVENUE);

        HBox filters = Ui.toolbar(new Label("Report"), kind, new Label("From"), from, new Label("To"), to,
                Ui.button("Run report", this::run, "btn-primary"), Ui.spacer(),
                Ui.button("Export CSV", () -> export(false)),
                Ui.button("Export PDF", () -> export(true)));
        summary.getStyleClass().add("section-title");
        getChildren().addAll(Ui.heading("Reports"), filters, summary, table);
    }

    private void run() {
        LocalDate start = from.getValue();
        LocalDate end = to.getValue();
        ReportService.Kind k = kind.getValue();
        if (start == null || end == null) {
            Ui.info("Choose both dates");
            return;
        }
        Ui.async(() -> AppServices.get().reports.run(k, start, end), (ReportTable t) -> show(t));
    }

    private void show(ReportTable t) {
        current = t;
        table.getColumns().clear();
        for (int i = 0; i < t.headers().size(); i++) {
            final int index = i;
            TableColumn<List<String>, String> col = new TableColumn<>(t.headers().get(i));
            col.setCellValueFactory(cell -> new javafx.beans.property.SimpleStringProperty(
                    index < cell.getValue().size() ? cell.getValue().get(index) : ""));
            col.setPrefWidth(160);
            table.getColumns().add(col);
        }
        table.getItems().setAll(t.rows());
        summary.setText(t.title() + "  ·  " + t.period() + (t.total() == null ? "" : "  ·  " + t.total()));
        shell.toast(t.rows().size() + " row(s)", false);
    }

    private void export(boolean pdf) {
        if (current == null) {
            Ui.info("Run a report first");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save report");
        chooser.setInitialFileName(current.title().replace(' ', '_') + "_" + LocalDate.now() + (pdf ? ".pdf" : ".csv"));
        chooser.getExtensionFilters().add(pdf
                ? new FileChooser.ExtensionFilter("PDF", "*.pdf")
                : new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        Path target = file.toPath();
        ReportTable snapshot = current;
        Ui.async(() -> {
            if (pdf) {
                AppServices.get().reports.exportPdf(snapshot, target, "Hotel");
            } else {
                AppServices.get().reports.exportCsv(snapshot, target);
            }
            return target;
        }, p -> shell.toast("Saved " + p, false));
    }
}
