package com.marketplace.shipping.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import com.marketplace.shipping.model.Destination;
import com.marketplace.shipping.model.Shipment;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
public class LabelService {

    private static final DateTimeFormatter DATE = DateTimeFormatter
            .ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Argentina/Buenos_Aires"));

    public byte[] pdf(Shipment shipment) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A6, 24, 24, 24, 24);
        try {
            PdfWriter.getInstance(document, output);
            document.open();

            Font title = new Font(Font.HELVETICA, 16, Font.BOLD);
            Font heading = new Font(Font.HELVETICA, 10, Font.BOLD);
            Font body = new Font(Font.HELVETICA, 9);

            paragraph(document, shipment.getCarrier() + " · " + shipment.getDeliveryType().name(),
                    title, Element.ALIGN_CENTER);
            paragraph(document, "Etiqueta de envío", heading, Element.ALIGN_CENTER);
            spacer(document);

            paragraph(document, "Seguimiento: " + shipment.getTrackingNumber(), heading,
                    Element.ALIGN_LEFT);
            paragraph(document, "Envío: " + shipment.getId(), body, Element.ALIGN_LEFT);
            paragraph(document, "Suborden: " + shipment.getSubOrderId(), body, Element.ALIGN_LEFT);
            spacer(document);

            paragraph(document, "Destinatario", heading, Element.ALIGN_LEFT);
            paragraph(document, shipment.getRecipientName(), body, Element.ALIGN_LEFT);
            Destination destination = shipment.getDestination();
            paragraph(document, destination.street() + ", " + destination.city()
                    + ", " + destination.province() + " (" + destination.postalCode() + ")",
                    body, Element.ALIGN_LEFT);
            spacer(document);

            paragraph(document, "Remitente", heading, Element.ALIGN_LEFT);
            paragraph(document, shipment.getSellerName() + " <" + shipment.getSellerEmail() + ">",
                    body, Element.ALIGN_LEFT);
            if (shipment.getPickupAddress() != null) {
                paragraph(document, "Retiro: " + shipment.getPickupAddress(), body, Element.ALIGN_LEFT);
            }
            spacer(document);

            paragraph(document, "Paquete", heading, Element.ALIGN_LEFT);
            paragraph(document, shipment.getPackageInfo().weightGrams() + " g · "
                    + shipment.getPackageInfo().lengthCm() + "x"
                    + shipment.getPackageInfo().widthCm() + "x"
                    + shipment.getPackageInfo().heightCm() + " cm", body, Element.ALIGN_LEFT);
            paragraph(document, "Creado: " + DATE.format(shipment.getCreatedAt()), body,
                    Element.ALIGN_LEFT);

            document.close();
            return output.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("no se pudo generar la etiqueta", exception);
        }
    }

    private void paragraph(Document document, String text, Font font, int alignment)
            throws DocumentException {
        Paragraph paragraph = new Paragraph(text == null ? "" : text, font);
        paragraph.setAlignment(alignment);
        document.add(paragraph);
    }

    private void spacer(Document document) throws DocumentException {
        document.add(new Paragraph(" ", new Font(Font.HELVETICA, 4)));
    }
}
