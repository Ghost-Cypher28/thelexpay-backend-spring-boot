package com.lexpay.api.service;

import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.lexpay.api.dto.BillDtos.BillResponse;
import com.lexpay.api.dto.BillDtos.TaskResponse;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class BillPdfService {

    private static final DeviceRgb NAVY = new DeviceRgb(20, 33, 61);
    private static final DeviceRgb GOLD = new DeviceRgb(197, 160, 71);
    private static final DeviceRgb LIGHT = new DeviceRgb(244, 247, 251);
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter GENERATED_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm").withZone(ZoneId.systemDefault());

    public byte[] generate(BillResponse bill) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfWriter writer = new PdfWriter(out);
            PdfDocument pdf = new PdfDocument(writer);
            Document document = new Document(pdf, PageSize.A4);
            document.setMargins(40, 40, 40, 40);

            PdfFont regular = PdfFontFactory.createFont(StandardFonts.HELVETICA);
            PdfFont bold = PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD);

            writeHeader(document, bill, bold, regular);
            writeParties(document, bill, bold, regular);
            writeTasks(document, bill, bold, regular);
            writeTotals(document, bill, bold, regular);
            writeFooter(document, regular);

            document.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to generate case PDF.", ex);
        }
    }

    private void writeHeader(Document document, BillResponse bill, PdfFont bold, PdfFont regular) {
        Paragraph brand = new Paragraph("THE LEXPAY")
                .setFont(bold).setFontSize(22).setFontColor(NAVY).setMarginBottom(0);
        Paragraph tagline = new Paragraph("Case Payment Statement")
                .setFont(regular).setFontSize(10).setFontColor(GOLD).setMarginTop(0).setMarginBottom(12);
        document.add(brand);
        document.add(tagline);

        Table banner = new Table(UnitValue.createPercentArray(new float[]{60, 40})).useAllAvailableWidth();
        banner.addCell(sectionCell("CASE: " + safe(bill.caseNumber()), bold, true));
        banner.addCell(sectionCell(bill.overdue() ? "OVERDUE" : String.valueOf(bill.status()),
                bold, false).setTextAlignment(TextAlignment.RIGHT));
        document.add(banner);

        Table meta = new Table(UnitValue.createPercentArray(new float[]{25, 75})).useAllAvailableWidth();
        meta.setMarginTop(12);
        meta.addCell(labelCell("Law Firm", bold));
        meta.addCell(valueCell(safe(bill.lawFirmName()), regular));
        meta.addCell(labelCell("Case Title", bold));
        meta.addCell(valueCell(safe(bill.caseTitle()), regular));
        meta.addCell(labelCell("Case Parties", bold));
        meta.addCell(valueCell(safe(bill.caseParties()), regular));
        meta.addCell(labelCell("Bill Date", bold));
        meta.addCell(valueCell(formatDate(bill.billDate()), regular));
        meta.addCell(labelCell("Due Date", bold));
        meta.addCell(valueCell(formatDate(bill.dueDate()), regular));
        document.add(meta);
    }

    private void writeParties(Document document, BillResponse bill, PdfFont bold, PdfFont regular) {
        document.add(new Paragraph("Client & Counsel").setFont(bold).setFontSize(12)
                .setFontColor(NAVY).setMarginTop(16).setMarginBottom(6));

        Table parties = new Table(UnitValue.createPercentArray(new float[]{25, 75})).useAllAvailableWidth();
        if (bill.client() != null) {
            parties.addCell(labelCell("Client", bold));
            parties.addCell(valueCell(safe(bill.client().clientName())
                    + (bill.client().clientCode() != null ? " (" + bill.client().clientCode() + ")" : ""), regular));
            parties.addCell(labelCell("Client Email", bold));
            parties.addCell(valueCell(safe(bill.client().email()), regular));
            parties.addCell(labelCell("Client Phone", bold));
            parties.addCell(valueCell(safe(bill.client().phoneNumber()), regular));
        }
        if (bill.assignedLawyer() != null) {
            parties.addCell(labelCell("Assigned Lawyer", bold));
            parties.addCell(valueCell(safe(bill.assignedLawyer().name()), regular));
            parties.addCell(labelCell("Lawyer Contact", bold));
            parties.addCell(valueCell(safe(bill.assignedLawyer().email()) + "  " + safe(bill.assignedLawyer().phone()), regular));
        }
        document.add(parties);
    }

    private void writeTasks(Document document, BillResponse bill, PdfFont bold, PdfFont regular) {
        document.add(new Paragraph("Tasks & Disbursements").setFont(bold).setFontSize(12)
                .setFontColor(NAVY).setMarginTop(16).setMarginBottom(6));

        Table table = new Table(UnitValue.createPercentArray(new float[]{4, 11, 14, 35, 8, 12, 16}))
                .useAllAvailableWidth();
        String[] headers = {"#", "Date", "Lawyer", "Task", "Hours", "Rate", "Amount"};
        for (String header : headers) {
            table.addCell(new Cell()
                    .add(new Paragraph(header).setFont(bold).setFontSize(8))
                    .setBackgroundColor(NAVY)
                    .setFontColor(ColorConstants.WHITE)
                    .setPadding(6)
                    .setBorder(Border.NO_BORDER));
        }

        List<TaskResponse> tasks = bill.tasks();
        if (tasks == null || tasks.isEmpty()) {
            table.addCell(new Cell(1, 7)
                    .add(new Paragraph("No tasks recorded for this case.").setFont(regular).setFontSize(9))
                    .setPadding(8));
        } else {
            int index = 1;
            for (TaskResponse task : tasks) {
                String description = safe(task.taskName());
                if (task.additionalDescription() != null && !task.additionalDescription().isBlank()) {
                    description += "\n" + task.additionalDescription();
                }
                table.addCell(bodyCell(String.valueOf(index++), regular, 8));
                table.addCell(bodyCell(formatDate(task.datePerformed()), regular, 8));
                table.addCell(bodyCell(safe(task.lawyerName()), regular, 8));
                table.addCell(bodyCell(description, regular, 8));
                table.addCell(bodyCell(formatNumber(task.hours()), regular, 8).setTextAlignment(TextAlignment.RIGHT));
                table.addCell(bodyCell(formatMoney(task.hourlyRate()), regular, 8).setTextAlignment(TextAlignment.RIGHT));
                table.addCell(bodyCell(formatMoney(task.amount()), regular, 7).setTextAlignment(TextAlignment.RIGHT));
            }
        }
        document.add(table);
    }

    private void writeTotals(Document document, BillResponse bill, PdfFont bold, PdfFont regular) {
        Table totals = new Table(UnitValue.createPercentArray(new float[]{60, 20, 20})).useAllAvailableWidth();
        totals.setMarginTop(12);
        totals.addCell(new Cell().setBorder(Border.NO_BORDER));
        totals.addCell(bodyCell("Subtotal", bold, 9).setTextAlignment(TextAlignment.RIGHT));
        totals.addCell(bodyCell(formatMoney(bill.subtotal()), regular, 9).setTextAlignment(TextAlignment.RIGHT));
        totals.addCell(new Cell().setBorder(Border.NO_BORDER));
        totals.addCell(bodyCell("VAT", bold, 9).setTextAlignment(TextAlignment.RIGHT));
        totals.addCell(bodyCell(formatMoney(bill.tax()), regular, 9).setTextAlignment(TextAlignment.RIGHT));
        totals.addCell(new Cell().setBorder(Border.NO_BORDER));
        totals.addCell(new Cell().setBackgroundColor(LIGHT).setBorder(new SolidBorder(GOLD, 0.5f))
                .add(new Paragraph("TOTAL").setFont(bold).setFontSize(10))
                .setTextAlignment(TextAlignment.RIGHT).setPadding(6));
        totals.addCell(new Cell().setBackgroundColor(LIGHT).setBorder(new SolidBorder(GOLD, 0.5f))
                .add(new Paragraph(formatMoney(bill.total())).setFont(bold).setFontSize(10))
                .setTextAlignment(TextAlignment.RIGHT).setPadding(6));
        document.add(totals);
    }

    private void writeFooter(Document document, PdfFont regular) {
        Paragraph footer = new Paragraph("Generated by LexPay Case Management on "
                + GENERATED_FORMAT.format(Instant.now()))
                .setFont(regular).setFontSize(8).setFontColor(ColorConstants.GRAY)
                .setTextAlignment(TextAlignment.CENTER).setMarginTop(24);
        document.add(footer);
    }

    private Cell sectionCell(String text, PdfFont font, boolean navy) {
        Cell cell = new Cell().setBorder(Border.NO_BORDER).setPadding(10);
        cell.setBackgroundColor(navy ? NAVY : GOLD);
        cell.add(new Paragraph(text).setFont(font).setFontSize(12).setFontColor(ColorConstants.WHITE));
        return cell;
    }

    private Cell labelCell(String text, PdfFont font) {
        return new Cell().setBorder(Border.NO_BORDER).setBackgroundColor(LIGHT).setPadding(6)
                .add(new Paragraph(text).setFont(font).setFontSize(9).setFontColor(NAVY));
    }

    private Cell valueCell(String text, PdfFont font) {
        return new Cell().setBorder(Border.NO_BORDER).setPadding(6)
                .add(new Paragraph(text).setFont(font).setFontSize(9));
    }

    private Cell bodyCell(String text, PdfFont font, float size) {
        return new Cell().setBorder(Border.NO_BORDER).setBorderBottom(new SolidBorder(LIGHT, 0.5f))
                .setPadding(5)
                .add(new Paragraph(text).setFont(font).setFontSize(size));
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private String formatDate(java.time.LocalDate date) {
        return date == null ? "-" : DATE_FORMAT.format(date);
    }

    private String formatNumber(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private String formatMoney(BigDecimal value) {
        BigDecimal amount = value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
        return "ZMW " + String.format("%,.2f", amount);
    }
}
