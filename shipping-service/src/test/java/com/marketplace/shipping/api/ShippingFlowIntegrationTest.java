package com.marketplace.shipping.api;

import com.marketplace.shipping.order.OrderClient;
import com.marketplace.shipping.order.SubOrderNotFoundException;
import com.marketplace.shipping.order.SubOrderSnapshot;
import com.marketplace.shipping.repository.ProcessedWebhookEventRepository;
import com.marketplace.shipping.repository.ShipmentRepository;
import com.marketplace.shipping.seller.SellerClient;
import com.marketplace.shipping.seller.SellerNotFoundException;
import com.marketplace.shipping.seller.SellerSnapshot;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ShippingFlowIntegrationTest {

    @LocalServerPort
    int port;

    @Value("${jwt.secret}")
    String jwtSecret;
    @Value("${internal.api-key}")
    String internalApiKey;

    @Autowired
    FakeOrderClient orders;
    @Autowired
    FakeSellerClient sellers;
    @Autowired
    ShipmentRepository shipments;
    @Autowired
    ProcessedWebhookEventRepository webhookEvents;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeOrderClient orderClient() {
            return new FakeOrderClient();
        }

        @Bean
        @Primary
        FakeSellerClient sellerClient(@Value("${jwt.secret}") String secret) {
            return new FakeSellerClient(secret);
        }
    }

    static class FakeOrderClient implements OrderClient {

        private final Map<String, SubOrderSnapshot> subOrders = new LinkedHashMap<>();
        private final List<String> statusCalls = new ArrayList<>();

        @Override
        public SubOrderSnapshot subOrder(String subOrderId) {
            SubOrderSnapshot snapshot = subOrders.get(subOrderId);
            if (snapshot == null) {
                throw new SubOrderNotFoundException(subOrderId);
            }
            return snapshot;
        }

        @Override
        public void updateStatus(String subOrderId, String status) {
            SubOrderSnapshot snapshot = subOrder(subOrderId);
            statusCalls.add(subOrderId + ":" + status);
            subOrders.put(subOrderId, new SubOrderSnapshot(snapshot.id(), snapshot.orderId(),
                    snapshot.buyerEmail(), snapshot.sellerId(), status));
        }

        void put(String id, String orderId, String buyerEmail, String sellerId, String status) {
            subOrders.put(id, new SubOrderSnapshot(id, orderId, buyerEmail, sellerId, status));
        }

        void reset() {
            subOrders.clear();
            statusCalls.clear();
        }
    }

    static class FakeSellerClient implements SellerClient {

        private final SecretKey key;
        private final Map<String, SellerSnapshot> byEmail = new LinkedHashMap<>();

        FakeSellerClient(String secret) {
            this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public SellerSnapshot me(String authorization) {
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new SellerNotFoundException();
            }
            String email = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(authorization.substring(7))
                    .getPayload().getSubject();
            SellerSnapshot seller = byEmail.get(email);
            if (seller == null) {
                throw new SellerNotFoundException();
            }
            return seller;
        }

        void put(String email, String id, String legalName, String status) {
            byEmail.put(email, new SellerSnapshot(id, email, legalName, status));
        }

        void reset() {
            byEmail.clear();
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        shipments.deleteAll();
        webhookEvents.deleteAll();
        orders.reset();
        sellers.reset();

        sellers.put("seller1@marketplace.test", "seller-1", "PC Parts SA", "APPROVED");
        sellers.put("seller2@marketplace.test", "seller-2", "Tech Store SRL", "APPROVED");
        orders.put("sub-1", "order-1", "ana@example.com", "seller-1", "PAID");
        orders.put("sub-2", "order-1", "ana@example.com", "seller-2", "PAID");
        orders.put("sub-3", "order-2", "ana@example.com", "seller-1", "PENDING_PAYMENT");
    }

    @Test
    void quotesHomeDeliveryForCaba() {
        RawResponse response = post("/api/v1/shipping/quotes", quoteBody("1043", 1500,
                20, 15, 10), null);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"zone\":\"CABA\""));
        assertTrue(response.body().contains("\"billableWeightGrams\":2000"));
        assertTrue(response.body().contains("\"carrier\":\"CORREO_ARGENTINO\""));
        assertTrue(response.body().contains("\"priceArs\":5400"));
        assertTrue(response.body().contains("\"carrier\":\"ANDREANI\""));
        assertTrue(response.body().contains("\"priceArs\":6900"));
        assertTrue(response.body().contains("\"deliveryType\":\"PICKUP_BRANCH\""));
        assertTrue(response.body().contains("\"priceArs\":0"));
    }

    @Test
    void quotesApplyGbaMultiplier() {
        RawResponse response = post("/api/v1/shipping/quotes", quoteBody("1900", 1000,
                10, 10, 10), null);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"zone\":\"GBA\""));
        assertTrue(response.body().contains("\"priceArs\":5405"));
        assertTrue(response.body().contains("\"priceArs\":6958"));
    }

    @Test
    void quotesUsesVolumetricWeightWhenItIsHigher() {
        RawResponse response = post("/api/v1/shipping/quotes", quoteBody("5000", 500,
                50, 40, 30), null);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"zone\":\"INTERIOR\""));
        assertTrue(response.body().contains("\"billableWeightGrams\":12000"));
    }

    @Test
    void quoteRejectsInvalidInput() {
        assertEquals(400, post("/api/v1/shipping/quotes",
                quoteBody("ABC", 1000, 10, 10, 10), null).status());
        assertEquals(400, post("/api/v1/shipping/quotes",
                quoteBody("1043", 0, 10, 10, 10), null).status());
        assertEquals(400, post("/api/v1/shipping/quotes",
                quoteBody("1043", 1000, 0, 10, 10), null).status());
    }

    @Test
    void rejectsInvalidBearerEvenOnPublicTrackingRoute() {
        assertEquals(401, get("/api/v1/shipping/tracking/TRK-123", "no-es-un-jwt").status());
    }

    @Test
    void createsShipmentAndSyncsOrderToPreparing() {
        RawResponse response = createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null);

        assertEquals(201, response.status());
        assertTrue(response.body().contains("\"status\":\"LABEL_CREATED\""));
        assertTrue(response.body().contains("\"sellerId\":\"seller-1\""));
        assertTrue(response.body().contains("\"buyerEmail\":\"ana@example.com\""));
        assertTrue(response.body().contains("\"carrier\":\"CORREO_ARGENTINO\""));
        assertTrue(response.body().contains("\"priceArs\":5400"));
        assertTrue(response.body().contains("\"trackingNumber\":\"TRK-"));
        assertTrue(orders.statusCalls.contains("sub-1:PREPARING"));
        assertEquals("PREPARING", orders.subOrder("sub-1").status());
    }

    @Test
    void rejectsShipmentForAnotherSellersSubOrder() {
        RawResponse response = createShipment("seller2@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null);

        assertEquals(403, response.status());
        assertTrue(shipments.findAll().isEmpty());
    }

    @Test
    void rejectsDuplicateShipmentForSameSubOrder() {
        assertEquals(201, createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null).status());

        assertEquals(409, createShipment("seller1@marketplace.test", "sub-1",
                "ANDREANI", null).status());
        assertEquals(1, shipments.count());
    }

    @Test
    void rejectsShipmentForUnpaidSubOrder() {
        assertEquals(409, createShipment("seller1@marketplace.test", "sub-3",
                "CORREO_ARGENTINO", null).status());
        assertTrue(shipments.findAll().isEmpty());
    }

    @Test
    void rejectsUnknownCarrierAndUnknownSubOrder() {
        assertEquals(400, createShipment("seller1@marketplace.test", "sub-1",
                "MOTO_PROPIA", null).status());
        assertEquals(404, createShipment("seller1@marketplace.test", "sub-99",
                "CORREO_ARGENTINO", null).status());
    }

    @Test
    void rejectsInvalidShipmentTextsAndIdentifiers() {
        assertEquals(400, createShipment("seller1@marketplace.test", "sub 1",
                "CORREO_ARGENTINO", null).status());

        String longRecipient = shipmentBody("sub-1", "CORREO_ARGENTINO", null)
                .replace("Ana Perez", "A".repeat(201));
        assertEquals(400, post("/api/v1/shipping/shipments", longRecipient,
                token("seller1@marketplace.test")).status());

        String longStreet = shipmentBody("sub-1", "CORREO_ARGENTINO", null)
                .replace("Av. Corrientes 1234", "C".repeat(201));
        assertEquals(400, post("/api/v1/shipping/shipments", longStreet,
                token("seller1@marketplace.test")).status());

        assertEquals(400, get("/api/v1/shipping/shipments/by-sub-order/por suborden",
                token("ana@example.com")).status());

        assertTrue(shipments.findAll().isEmpty());
    }

    @Test
    void downloadsLabelPdfForBuyerAndSeller() {
        String id = id(createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null));

        RawResponse buyer = get("/api/v1/shipping/shipments/" + id + "/label",
                token("ana@example.com"));
        assertEquals(200, buyer.status());
        assertTrue(buyer.contentType().startsWith("application/pdf"));
        assertTrue(buyer.body().startsWith("%PDF"));

        RawResponse seller = get("/api/v1/shipping/shipments/" + id + "/label",
                token("seller1@marketplace.test"));
        assertEquals(200, seller.status());
    }

    @Test
    void hidesShipmentFromUnrelatedUsers() {
        String id = id(createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null));

        assertEquals(200, get("/api/v1/shipping/shipments/" + id,
                token("ana@example.com")).status());
        assertEquals(200, get("/api/v1/shipping/shipments/" + id,
                token("seller1@marketplace.test")).status());
        assertEquals(403, get("/api/v1/shipping/shipments/" + id,
                token("otra@example.com")).status());
        assertEquals(401, get("/api/v1/shipping/shipments/" + id, null).status());
        assertEquals(404, get("/api/v1/shipping/shipments/no-existe",
                token("ana@example.com")).status());
    }

    @Test
    void tracksShipmentPubliclyByTrackingNumber() {
        RawResponse created = createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null);
        String tracking = field(created.body(), "trackingNumber");
        assertNotNull(tracking);

        RawResponse trackingResponse = get("/api/v1/shipping/tracking/" + tracking, null);
        assertEquals(200, trackingResponse.status());
        assertTrue(trackingResponse.body().contains("\"status\":\"LABEL_CREATED\""));
        assertTrue(trackingResponse.body().contains("Etiqueta generada"));
        assertFalse(trackingResponse.body().contains("buyerEmail"));

        assertEquals(404, get("/api/v1/shipping/tracking/TRK-NOEXISTE", null).status());
    }

    @Test
    void sellerAdvancesHomeDeliveryAndSyncsOrder() {
        String id = id(createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null));

        assertStatus(id, "seller1@marketplace.test", "PICKED_UP", 200);
        assertTrue(orders.statusCalls.contains("sub-1:SHIPPED"));

        assertStatus(id, "seller1@marketplace.test", "IN_TRANSIT", 200);
        assertStatus(id, "seller1@marketplace.test", "OUT_FOR_DELIVERY", 200);
        RawResponse delivered = assertStatus(id, "seller1@marketplace.test", "DELIVERED", 200);
        assertTrue(delivered.body().contains("\"status\":\"DELIVERED\""));
        assertTrue(orders.statusCalls.contains("sub-1:DELIVERED"));
        assertEquals("DELIVERED", orders.subOrder("sub-1").status());
    }

    @Test
    void rejectsInvalidTransitionAndForeignSellerUpdate() {
        String id = id(createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null));

        assertStatus(id, "seller1@marketplace.test", "DELIVERED", 409);
        assertStatus(id, "seller2@marketplace.test", "PICKED_UP", 403);
        assertEquals("PREPARING", orders.subOrder("sub-1").status());
    }

    @Test
    void supportsPickupAtBranch() {
        RawResponse created = createShipment("seller1@marketplace.test", "sub-1",
                "PICKUP_BRANCH", null);
        assertEquals(201, created.status());
        assertTrue(created.body().contains("\"deliveryType\":\"PICKUP_BRANCH\""));
        assertTrue(created.body().contains("\"pickupAddress\":\"Av. Corrientes 1234, CABA\""));
        assertTrue(created.body().contains("\"priceArs\":0"));

        String id = id(created);
        assertStatus(id, "seller1@marketplace.test", "READY_FOR_PICKUP", 200);
        RawResponse delivered = assertStatus(id, "seller1@marketplace.test", "DELIVERED", 200);
        assertTrue(delivered.body().contains("\"status\":\"DELIVERED\""));
        assertTrue(orders.statusCalls.contains("sub-1:DELIVERED"));
    }

    @Test
    void supportsPickupAtSellerAndRequiresAddress() {
        assertEquals(400, createShipment("seller1@marketplace.test", "sub-1",
                "PICKUP_SELLER", null).status());

        RawResponse created = createShipment("seller1@marketplace.test", "sub-1",
                "PICKUP_SELLER", "Av. Rivadavia 100");
        assertEquals(201, created.status());
        assertTrue(created.body().contains("\"pickupAddress\":\"Av. Rivadavia 100\""));
        assertTrue(created.body().contains("\"deliveryType\":\"PICKUP_SELLER\""));
    }

    @Test
    void webhookRequiresInternalKey() {
        RawResponse created = createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null);
        String tracking = field(created.body(), "trackingNumber");

        assertEquals(401, post("/api/v1/shipping/webhooks/tracking",
                webhookBody("evt-1", tracking, "PICKED_UP"), null).status());
    }

    @Test
    void webhookIsIdempotentByEventId() {
        RawResponse created = createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null);
        String tracking = field(created.body(), "trackingNumber");

        RawResponse first = post("/api/v1/shipping/webhooks/tracking",
                webhookBody("evt-1", tracking, "PICKED_UP"), internalApiKey);
        assertEquals(200, first.status());
        assertTrue(first.body().contains("\"status\":\"PICKED_UP\""));

        RawResponse duplicate = post("/api/v1/shipping/webhooks/tracking",
                webhookBody("evt-1", tracking, "DELIVERED"), internalApiKey);
        assertEquals(200, duplicate.status());
        assertTrue(duplicate.body().contains("\"status\":\"PICKED_UP\""));
        assertFalse(duplicate.body().contains("PICKED_UP\",\"description\":\"El envío fue entregado\""));
        assertEquals(1, webhookEvents.count());

        RawResponse second = post("/api/v1/shipping/webhooks/tracking",
                webhookBody("evt-2", tracking, "IN_TRANSIT"), internalApiKey);
        assertEquals(200, second.status());
        assertTrue(second.body().contains("\"status\":\"IN_TRANSIT\""));
        assertEquals(2, webhookEvents.count());
    }

    @Test
    void webhookRejectsInvalidTransitionAndMissingTracking() {
        RawResponse created = createShipment("seller1@marketplace.test", "sub-1",
                "CORREO_ARGENTINO", null);
        String tracking = field(created.body(), "trackingNumber");

        assertEquals(409, post("/api/v1/shipping/webhooks/tracking",
                webhookBody("evt-1", tracking, "DELIVERED"), internalApiKey).status());
        assertEquals(404, post("/api/v1/shipping/webhooks/tracking",
                webhookBody("evt-2", "TRK-NOEXISTE", "IN_TRANSIT"), internalApiKey).status());
        assertEquals(400, post("/api/v1/shipping/webhooks/tracking",
                "{\"trackingNumber\":\"" + tracking + "\"}", internalApiKey).status());
    }

    private RawResponse createShipment(String email, String subOrderId, String carrier,
                                       String pickupAddress) {
        return post("/api/v1/shipping/shipments",
                shipmentBody(subOrderId, carrier, pickupAddress), token(email));
    }

    private RawResponse assertStatus(String id, String email, String status, int expected) {
        RawResponse response = patch("/api/v1/shipping/shipments/" + id + "/status",
                "{\"status\":\"" + status + "\"}", token(email));
        assertEquals(expected, response.status());
        return response;
    }

    private String quoteBody(String postalCode, int weightGrams, int lengthCm, int widthCm,
                             int heightCm) {
        return "{\"destinationPostalCode\":\"" + postalCode + "\","
                + "\"weightGrams\":" + weightGrams + ","
                + "\"lengthCm\":" + lengthCm + ","
                + "\"widthCm\":" + widthCm + ","
                + "\"heightCm\":" + heightCm + "}";
    }

    private String shipmentBody(String subOrderId, String carrier, String pickupAddress) {
        return "{\"subOrderId\":\"" + subOrderId + "\","
                + "\"recipientName\":\"Ana Perez\","
                + "\"destination\":{\"postalCode\":\"1043\",\"street\":\"Av. Corrientes 1234\","
                + "\"city\":\"CABA\",\"province\":\"CABA\"},"
                + "\"packageInfo\":{\"weightGrams\":1500,\"lengthCm\":20,"
                + "\"widthCm\":15,\"heightCm\":10},"
                + "\"carrier\":\"" + carrier + "\""
                + (pickupAddress == null ? "" : ",\"pickupAddress\":\"" + pickupAddress + "\"")
                + "}";
    }

    private String webhookBody(String eventId, String tracking, String status) {
        return "{\"eventId\":\"" + eventId + "\",\"trackingNumber\":\"" + tracking + "\","
                + "\"status\":\"" + status + "\"}";
    }

    private RawResponse post(String path, String body, String credential) {
        RestClient.RequestBodySpec spec = http.post().uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
        return exchange(spec, credential);
    }

    private RawResponse get(String path, String token) {
        var spec = http.get().uri(path);
        return exchange(spec, token);
    }

    private RawResponse patch(String path, String body, String token) {
        var spec = http.patch().uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
        return exchange(spec, token);
    }

    private RawResponse exchange(RestClient.RequestHeadersSpec<?> spec, String credential) {
        if (credential != null) {
            if (credential.equals(internalApiKey)) {
                spec = spec.header("X-Internal-Api-Key", credential);
            } else {
                spec = spec.header("Authorization", "Bearer " + credential);
            }
        }
        return spec.exchange((request, response) -> new RawResponse(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.ISO_8859_1),
                response.getHeaders().getContentType() == null
                        ? "" : response.getHeaders().getContentType().toString()));
    }

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject(email).claim("role", "BUYER").signWith(key).compact();
    }

    private String id(RawResponse response) {
        return field(response.body(), "id");
    }

    private String field(String body, String name) {
        String marker = "\"" + name + "\":\"";
        int start = body.indexOf(marker);
        if (start < 0) {
            return null;
        }
        start += marker.length();
        int end = body.indexOf('"', start);
        return end < 0 ? null : body.substring(start, end);
    }

    record RawResponse(int status, String body, String contentType) {
    }
}
