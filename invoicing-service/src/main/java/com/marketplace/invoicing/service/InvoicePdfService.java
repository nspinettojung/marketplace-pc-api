package com.marketplace.invoicing.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.marketplace.invoicing.model.Invoice;
import com.marketplace.invoicing.model.InvoiceLine;
import com.marketplace.invoicing.model.InvoiceType;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
public class InvoicePdfService {

    private static final DateTimeFormatter DATE = DateTimeFormatter
            .ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Argentina/Buenos_Aires"));
    private static final DateTimeFormatter DAY = DateTimeFormatter
            .ofPattern("dd/MM/yyyy")
            .withZone(ZoneId.of("America/Argentina/Buenos_Aires"));

    private static final Font TITLE = new Font(Font.HELVETICA, 17, Font.BOLD);
    private static final Font HEADING = new Font(Font.HELVETICA, 10, Font.BOLD);
    private static final Font BODY = new Font(Font.HELVETICA, 9);
    private static final Font SMALL = new Font(Font.HELVETICA, 8);
    private static final Font TOTAL = new Font(Font.HELVETICA, 11, Font.BOLD);

    public byte[] pdf(Invoice invoice) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 48, 48, 48, 48);
        try {
            PdfWriter.getInstance(document, output);
            document.open();

            paragraph(document, "FACTURA ELECTRÓNICA", TITLE, Element.ALIGN_CENTER);
            paragraph(document, "Comprobante simulado - sin validez fiscal", SMALL,
                    Element.ALIGN_CENTER);
            spacer(document);

            paragraph(document, typeLabel(invoice) + " " + invoice.getNumber(), HEADING,
                    Element.ALIGN_LEFT);
            paragraph(document, "CAE: " + invoice.getCae() + " · Vencimiento CAE: "
                    + DAY.format(invoice.getCaeExpiresAt()), BODY, Element.ALIGN_LEFT);
            paragraph(document, "Emitida: " + DATE.format(invoice.getIssuedAt()), BODY,
                    Element.ALIGN_LEFT);
            paragraph(document, "Orden: " + invoice.getOrderId() + " · Suborden: "
                    + invoice.getSubOrderId() + " · Pago: " + invoice.getPaymentId(), SMALL,
                    Element.ALIGN_LEFT);
            spacer(document);

            if (invoice.getType() == InvoiceType.SALE) {
                party(document, "Emisor", invoice.getSellerLegalName(), invoice.getSellerCuit(),
                        invoice.getSellerEmail());
                party(document, "Receptor", "Comprador", null, invoice.getBuyerEmail());
            } else {
                party(document, "Emisor", "Marketplace SA", "30-00000000-0",
                        "facturacion@marketplace.test");
                party(document, "Receptor", invoice.getSellerLegalName(), invoice.getSellerCuit(),
                        invoice.getSellerEmail());
            }
            spacer(document);

            lines(document, invoice);
            spacer(document);

            paragraph(document, "TOTAL " + invoice.getCurrency() + ": $ "
                    + invoice.getTotalArs().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                    TOTAL, Element.ALIGN_RIGHT);
            if (invoice.getCommissionRate() != null) {
                paragraph(document, "Comisión aplicada: " + percent(invoice.getCommissionRate())
                        + " sobre el subtotal de la suborden", BODY, Element.ALIGN_RIGHT);
            }
            spacer(document);

            paragraph(document, "Documento generado por el marketplace. La numeración, el punto de "
                    + "venta y el CAE son simulados para desarrollo.", SMALL, Element.ALIGN_LEFT);

            document.close();
            return output.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("no se pudo generar la factura", exception);
        }
    }

    private void lines(Document document, Invoice invoice) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{5f, 1.1f, 2.2f, 2.2f});
        table.setWidthPercentage(100);
        headerCell(table, "Descripción");
        headerCell(table, "Cant.");
        headerCell(table, "Precio unitario");
        headerCell(table, "Subtotal");

        for (InvoiceLine line : invoice.getLines()) {
            bodyCell(table, line.getDescription(), Element.ALIGN_LEFT);
            bodyCell(table, String.valueOf(line.getQuantity()), Element.ALIGN_CENTER);
            bodyCell(table, money(line.getUnitPriceArs()), Element.ALIGN_RIGHT);
            bodyCell(table, money(line.getSubtotalArs()), Element.ALIGN_RIGHT);
        }
        document.add(table);
    }

    private void headerCell(PdfPTable table, String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, HEADING));
        cell.setPadding(5);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        table.addCell(cell);
    }

    private void bodyCell(PdfPTable table, String text, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, BODY));
        cell.setPadding(4);
        cell.setHorizontalAlignment(alignment);
        table.addCell(cell);
    }

    private void party(Document document, String label, String name, String cuit, String email)
            throws DocumentException {
        paragraph(document, label, HEADING, Element.ALIGN_LEFT);
        paragraph(document, nonNull(name), BODY, Element.ALIGN_LEFT);
        if (cuit != null && !cuit.isBlank()) {
            paragraph(document, "CUIT: " + cuit, BODY, Element.ALIGN_LEFT);
        }
        paragraph(document, nonNull(email), BODY, Element.ALIGN_LEFT);
        spacer(document);
    }

    private String typeLabel(Invoice invoice) {
        return invoice.getType() == InvoiceType.SALE
                ? "Factura de venta"
                : "Factura de comisión";
    }

    private String money(BigDecimal amount) {
        return "$ " + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private String percent(BigDecimal rate) {
        return rate.multiply(BigDecimal.valueOf(100))
                .stripTrailingZeros()
                .toPlainString() + "%";
    }

    private String nonNull(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private void paragraph(Document document, String text, Font font, int alignment)
            throws DocumentException {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setAlignment(alignment);
        document.add(paragraph);
    }

    private void spacer(Document document) throws DocumentException {
        document.add(new Paragraph(" ", new Font(Font.HELVETICA, 4)));
    }
}
