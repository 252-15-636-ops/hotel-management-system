package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.BillingRepository.InvoiceSummary;
import com.hotelmanagement.repository.BillingRepository.PaymentRow;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.service.BillingService.InvoiceDetail;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Invoices, payment history, payments, refunds and added charges (FR-07). */
public final class BillingView extends VBox {

    private final Shell shell;
    private final TableView<InvoiceSummary> table = Ui.table();
    private final TextArea detail = new TextArea();
    private final ComboBox<InvoiceStatus> filter = new ComboBox<>(FXCollections.observableArrayList(InvoiceStatus.values()));
    private final TextField search = Ui.search("Invoice number or guest");
    private InvoiceDetail current;

    public BillingView(Shell shell) {
        super(12);
        this.shell = shell;
        filter.setPromptText("All statuses");
        filter.setOnAction(e -> refresh());
        search.setOnAction(e -> refresh());
        detail.setEditable(false);
        detail.setPrefRowCount(14);
        detail.getStyleClass().add("detail-text");

        table.getColumns().addAll(
                Ui.col("Invoice", InvoiceSummary::number, 170),
                Ui.col("Guest", InvoiceSummary::guestName, 180),
                Ui.col("Status", InvoiceSummary::status, 120),
                Ui.col("Total", s -> s.total().format(), 110),
                Ui.col("Paid", s -> s.paid().format(), 110),
                Ui.col("Balance", s -> s.balance().format(), 110));
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null) {
                loadDetail(b.id());
            }
        });

        HBox bar = Ui.toolbar(search, filter, Ui.button("Search", this::refresh), Ui.spacer());
        if (AppServices.get().auth.can(Permission.PAYMENT_MANAGE)) {
            bar.getChildren().add(Ui.button("Record payment", this::payment, "btn-primary"));
        }
        if (AppServices.get().auth.can(Permission.REFUND_MANAGE)) {
            bar.getChildren().add(Ui.button("Refund", this::refund, "btn-danger"));
        }
        if (AppServices.get().auth.can(Permission.INVOICE_MANAGE)) {
            bar.getChildren().add(Ui.button("Add charge", this::addCharge));
        }
        getChildren().addAll(Ui.heading("Billing"), bar, table, Ui.muted("Selected invoice"), detail);
        refresh();
    }

    public void refresh() {
        InvoiceStatus status = filter.getValue();
        String text = search.getText();
        Ui.async(() -> AppServices.get().billing.list(status, text),
                (List<InvoiceSummary> list) -> table.getItems().setAll(list));
    }

    private void loadDetail(long invoiceId) {
        Ui.async(() -> AppServices.get().billing.detail(invoiceId), d -> {
            current = d;
            detail.setText(render(d));
        });
    }

    private String render(InvoiceDetail d) {
        var inv = d.invoice();
        StringBuilder sb = new StringBuilder();
        sb.append("Invoice ").append(inv.getInvoiceNumber()).append("   Status: ").append(inv.getStatus()).append('\n');
        sb.append("----------------------------------------------------------------\n");
        for (InvoiceItem item : inv.getItems()) {
            sb.append(String.format("%-48s %4d x %10s = %12s%n", item.getDescription(), item.getQuantity(),
                    item.getUnitPrice().format(), item.lineTotal().format()));
        }
        sb.append("----------------------------------------------------------------\n");
        sb.append(String.format("%-48s %30s%n", "Subtotal", inv.subtotal().format()));
        sb.append(String.format("%-48s %30s%n", "Discount", "- " + inv.getDiscount().format()));
        sb.append(String.format("%-48s %30s%n", "Tax (" + inv.getTaxRate().stripTrailingZeros().toPlainString() + "%)", inv.taxAmount().format()));
        sb.append(String.format("%-48s %30s%n", "Total", inv.total().format()));
        sb.append(String.format("%-48s %30s%n", "Paid", inv.paidAmount().format()));
        sb.append(String.format("%-48s %30s%n", "Balance due", inv.balanceDue().format()));
        sb.append("\nPayments\n");
        for (PaymentRow p : d.payments()) {
            sb.append(String.format("  %s  %-18s %12s  %s%n", p.paidAt().toString().replace('T', ' ').substring(0, 16),
                    p.method().getDisplayName(), p.amount().format(), p.reference() == null ? "" : p.reference()));
        }
        if (d.payments().isEmpty()) {
            sb.append("  none yet\n");
        }
        return sb.toString();
    }

    private InvoiceSummary selectedInvoice() {
        InvoiceSummary s = table.getSelectionModel().getSelectedItem();
        if (s == null) {
            Ui.info("Select an invoice first");
        }
        return s;
    }

    private void payment() {
        InvoiceSummary s = selectedInvoice();
        if (s == null) {
            return;
        }
        ComboBox<PaymentMethod> method = new ComboBox<>(FXCollections.observableArrayList(PaymentMethod.values()));
        method.setValue(PaymentMethod.CASH);
        TextField amount = new TextField(s.balance().toString());
        TextField reference = new TextField();
        reference.setPromptText("Receipt, card last 4, bank or mobile reference");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Method"), method);
        g.addRow(1, new Label("Amount"), amount);
        g.addRow(2, new Label("Reference"), reference);
        g.add(Ui.muted("Balance due: " + s.balance().format()), 1, 3);
        Ui.dialog("Record payment for " + s.number(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            BigDecimal value;
            try {
                value = new BigDecimal(amount.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Amount must be a number");
                return;
            }
            if (!Ui.confirm("Record " + value + " by " + method.getValue().getDisplayName() + "?")) {
                return;
            }
            Ui.async(() -> AppServices.get().billing.recordPayment(s.id(), method.getValue(), value, reference.getText()),
                    inv -> {
                        shell.toast("Payment recorded. Balance now " + inv.balanceDue().format(), false);
                        refresh();
                        loadDetail(s.id());
                    });
        });
    }

    private void refund() {
        InvoiceSummary s = selectedInvoice();
        if (s == null) {
            return;
        }
        Ui.async(() -> AppServices.get().billing.refundable(s.id()), (List<PaymentRow> payments) -> {
            if (payments.isEmpty()) {
                Ui.info("No payment on this invoice can be refunded");
                return;
            }
            ComboBox<PaymentRow> source = new ComboBox<>(FXCollections.observableArrayList(payments));
            source.setValue(payments.get(0));
            source.setConverter(new javafx.util.StringConverter<>() {
                @Override
                public String toString(PaymentRow p) {
                    return p == null ? "" : p.method().getDisplayName() + " " + p.amount().format() + " available";
                }

                @Override
                public PaymentRow fromString(String s) {
                    return null;
                }
            });
            TextField amount = new TextField(source.getValue().amount().toString());
            TextField reason = new TextField();
            reason.setPromptText("Reason is required");
            GridPane g = Ui.form();
            g.addRow(0, new Label("Payment"), source);
            g.addRow(1, new Label("Amount"), amount);
            g.addRow(2, new Label("Reason *"), reason);
            Ui.dialog("Refund on " + s.number(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                BigDecimal value;
                try {
                    value = new BigDecimal(amount.getText().trim());
                } catch (NumberFormatException e) {
                    Ui.error("Amount must be a number");
                    return;
                }
                long paymentId = source.getValue().id();
                String why = reason.getText();
                if (!Ui.confirm("Refund " + value + "? This cannot be undone from the app.")) {
                    return;
                }
                Ui.async(() -> AppServices.get().billing.refund(s.id(), paymentId, value, why), inv -> {
                    shell.toast("Refund recorded. Balance now " + inv.balanceDue().format(), false);
                    refresh();
                    loadDetail(s.id());
                });
            });
        });
    }

    private void addCharge() {
        InvoiceSummary s = selectedInvoice();
        if (s == null) {
            return;
        }
        TextField description = new TextField();
        description.setPromptText("For example: laundry, extra bed");
        TextField quantity = new TextField("1");
        TextField unit = new TextField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("Description *"), description);
        g.addRow(1, new Label("Quantity"), quantity);
        g.addRow(2, new Label("Unit price"), unit);
        Ui.dialog("Add charge to " + s.number(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            int qty;
            BigDecimal price;
            try {
                qty = Integer.parseInt(quantity.getText().trim());
                price = new BigDecimal(unit.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Quantity must be a whole number and unit price a number");
                return;
            }
            Ui.async(() -> AppServices.get().billing.addCharge(s.id(), description.getText(), qty, price), inv -> {
                shell.toast("Charge added", false);
                refresh();
                loadDetail(s.id());
            });
        });
    }
}
