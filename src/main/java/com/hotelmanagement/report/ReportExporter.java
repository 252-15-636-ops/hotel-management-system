package com.hotelmanagement.report;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Writes a ReportTable as CSV (UTF-8 with BOM, so Excel opens it correctly) or PDF (OpenPDF). */
public final class ReportExporter {

    public void toCsv(ReportTable table, Path file) throws HotelException {
        StringBuilder sb = new StringBuilder();
        sb.append('﻿');
        sb.append(table.title()).append(System.lineSeparator());
        sb.append(table.period()).append(System.lineSeparator());
        sb.append(String.join(",", table.headers())).append(System.lineSeparator());
        for (List<String> row : table.rows()) {
            sb.append(row.stream().map(ReportExporter::csvCell).reduce((a, b) -> a + "," + b).orElse(""))
                    .append(System.lineSeparator());
        }
        if (table.total() != null) {
            sb.append(csvCell(table.total())).append(System.lineSeparator());
        }
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ValidationException("Could not write the CSV file: " + e.getMessage());
        }
    }

    public void toPdf(ReportTable table, Path file, String hotelName) throws HotelException {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                Document doc = new Document(PageSize.A4.rotate(), 36, 36, 40, 40);
                PdfWriter.getInstance(doc, out);
                doc.open();
                Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
                Font small = FontFactory.getFont(FontFactory.HELVETICA, 10);
                doc.add(new Paragraph(hotelName == null ? "Hotel" : hotelName, small));
                doc.add(new Paragraph(table.title(), title));
                doc.add(new Paragraph(table.period(), small));
                doc.add(new Paragraph(" "));

                PdfPTable pdf = new PdfPTable(table.headers().size());
                pdf.setWidthPercentage(100);
                Font head = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
                for (String h : table.headers()) {
                    PdfPCell cell = new PdfPCell(new Phrase(h, head));
                    cell.setBackgroundColor(new java.awt.Color(0x1F, 0x4E, 0x79));
                    cell.setPhrase(new Phrase(h, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, java.awt.Color.WHITE)));
                    pdf.addCell(cell);
                }
                for (List<String> row : table.rows()) {
                    for (String value : row) {
                        pdf.addCell(new Phrase(value, small));
                    }
                }
                doc.add(pdf);
                doc.add(new Paragraph(" "));
                if (table.total() != null) {
                    doc.add(new Paragraph(table.total(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11)));
                }
                doc.close();
            }
        } catch (IOException | com.lowagie.text.DocumentException e) {
            throw new ValidationException("Could not write the PDF file: " + e.getMessage());
        }
    }

    private static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        boolean quote = value.contains(",") || value.contains("\"") || value.contains("\n");
        String escaped = value.replace("\"", "\"\"");
        return quote ? "\"" + escaped + "\"" : escaped;
    }
}
