package com.marketplace.cart.api;

import com.marketplace.cart.catalog.CatalogClient;
import com.marketplace.cart.catalog.OfferSnapshot;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CartFlowIntegrationTest {

    @LocalServerPort int port;

    @Value("${jwt.secret}") String jwtSecret;

    RestClient http;

    @TestConfiguration
    static class FakeCatalog {

        @Bean
        @Primary
        CatalogClient catalogClient() {
            Map<String, OfferSnapshot> offers = Map.of(
                    "offer-1", new OfferSnapshot("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1",
                            new BigDecimal("100000"), 5, true),
                    "offer-2", new OfferSnapshot("offer-2", "ram-1", "RAM 16GB", "seller-2",
                            new BigDecimal("50000"), 2, true),
                    "offer-off", new OfferSnapshot("offer-off", "gpu-1", "GPU apagada", "seller-1",
                            new BigDecimal("900000"), 3, false),
                    "offer-zero", new OfferSnapshot("offer-zero", "psu-1", "Fuente sin stock", "seller-1",
                            new BigDecimal("80000"), 0, true));
            return offerId -> offers.get(offerId);
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void createsAndReadsEmptyCart() {
        CartController.CartResponse created = createCart();

        assertNotNull(created);
        assertNotNull(created.id());
        assertEquals(0, created.items().size());
        assertEquals(0, created.total().compareTo(BigDecimal.ZERO));

        CartController.CartResponse fetched = http.get()
                .uri("/api/v1/carts/{id}", created.id())
                .retrieve().body(CartController.CartResponse.class);

        assertNotNull(fetched);
        assertEquals(created.id(), fetched.id());
        assertEquals(0, fetched.items().size());
    }

    @Test
    void addsItemsAndAccumulatesSameOffer() {
        String cartId = createCart().id();

        CartController.CartResponse first = addItem(cartId, "offer-1", 2);
        assertEquals(1, first.items().size());
        CartController.ItemResponse line = first.items().get(0);
        assertEquals("offer-1", line.offerId());
        assertEquals("cpu-1", line.productId());
        assertEquals("Ryzen 5 7600", line.name());
        assertEquals(2, line.quantity());
        assertEquals(0, line.unitPriceArs().compareTo(new BigDecimal("100000")));
        assertEquals(0, line.subtotal().compareTo(new BigDecimal("200000")));
        assertEquals(0, first.total().compareTo(new BigDecimal("200000")));

        CartController.CartResponse accumulated = addItem(cartId, "offer-1", 1);
        assertEquals(1, accumulated.items().size());
        assertEquals(3, accumulated.items().get(0).quantity());
        assertEquals(0, accumulated.total().compareTo(new BigDecimal("300000")));

        CartController.CartResponse withSecond = addItem(cartId, "offer-2", 1);
        assertEquals(2, withSecond.items().size());
        assertEquals(0, withSecond.total().compareTo(new BigDecimal("350000")));

        CartController.CartResponse fetched = http.get()
                .uri("/api/v1/carts/{id}", cartId)
                .retrieve().body(CartController.CartResponse.class);
        assertEquals(2, fetched.items().size());
        assertEquals(0, fetched.total().compareTo(new BigDecimal("350000")));
    }

    @Test
    void rejectsInvalidQuantity() {
        String cartId = createCart().id();

        assertEquals(400, addItemStatus(cartId, "offer-1", 0));
        assertEquals(400, addItemStatus(cartId, "offer-1", -3));
        assertEquals(400, addItemStatus(cartId, "offer-1", 1000));

        CartController.CartResponse cart = http.get()
                .uri("/api/v1/carts/{id}", cartId)
                .retrieve().body(CartController.CartResponse.class);
        assertEquals(0, cart.items().size());
    }

    @Test
    void rejectsInvalidOfferIdAndTooManyLines() {
        String cartId = createCart().id();
        assertEquals(400, addItemStatus(cartId, "offer 1", 1));
        assertEquals(400, addItemStatus(cartId, "o".repeat(129), 1));

        CartController.AddItemRequest[] tooMany = new CartController.AddItemRequest[101];
        for (int index = 0; index < tooMany.length; index++) {
            tooMany[index] = new CartController.AddItemRequest("offer-" + index, 1);
        }
        assertEquals(400, replaceOwnStatus(token("ana@example.com"), tooMany));
    }

    @Test
    void rejectsUnknownUnavailableOrOutOfStockOffer() {
        String cartId = createCart().id();

        assertEquals(404, addItemStatus(cartId, "no-existe", 1));
        assertEquals(409, addItemStatus(cartId, "offer-off", 1));
        assertEquals(409, addItemStatus(cartId, "offer-zero", 1));
        assertEquals(409, addItemStatus(cartId, "offer-1", 6));

        assertEquals(200, addItemStatus(cartId, "offer-1", 5));
        assertEquals(409, addItemStatus(cartId, "offer-1", 1));
    }

    @Test
    void updatesAndRemovesItem() {
        String cartId = createCart().id();
        addItem(cartId, "offer-1", 2);
        addItem(cartId, "offer-2", 1);

        CartController.CartResponse updated = http.patch()
                .uri("/api/v1/carts/{id}/items/{offerId}", cartId, "offer-1")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("quantity", 4))
                .retrieve().body(CartController.CartResponse.class);
        assertEquals(2, updated.items().size());
        assertEquals(4, updated.items().get(0).quantity());
        assertEquals(0, updated.total().compareTo(new BigDecimal("450000")));

        int invalid = http.patch()
                .uri("/api/v1/carts/{id}/items/{offerId}", cartId, "offer-1")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("quantity", 0))
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(400, invalid);

        int removed = http.delete()
                .uri("/api/v1/carts/{id}/items/{offerId}", cartId, "offer-2")
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(204, removed);

        CartController.CartResponse afterDelete = http.get()
                .uri("/api/v1/carts/{id}", cartId)
                .retrieve().body(CartController.CartResponse.class);
        assertEquals(1, afterDelete.items().size());
        assertEquals("offer-1", afterDelete.items().get(0).offerId());
        assertEquals(0, afterDelete.total().compareTo(new BigDecimal("400000")));

        int missing = http.delete()
                .uri("/api/v1/carts/{id}/items/{offerId}", cartId, "no-existe")
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(404, missing);
    }

    @Test
    void clearsAllItemsOfOwnCart() {
        String ana = token("ana@example.com");
        CartController.CartResponse cart = ownCart(ana);
        addItemAs(cart.id(), "offer-1", 2, ana);
        addItemAs(cart.id(), "offer-2", 1, ana);

        int cleared = http.delete()
                .uri("/api/v1/cart/items")
                .header("Authorization", "Bearer " + ana)
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(204, cleared);

        CartController.CartResponse empty = ownCart(ana);
        assertEquals(0, empty.items().size());
        assertEquals(0, empty.total().compareTo(BigDecimal.ZERO));
    }

    @Test
    void clearingCartRequiresTokenAndReturnsJsonError() {
        int status = http.delete()
                .uri("/api/v1/cart/items")
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(401, status);

        String body = http.delete()
                .uri("/api/v1/cart/items")
                .exchange((request, response) ->
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
        assertTrue(body.contains("\"status\":401"));
        assertTrue(body.contains("se requiere autenticación"));
    }

    @Test
    void registeredCartRequiresTokenAndBelongsToBuyer() {
        assertEquals(401, statusOf(http.get().uri("/api/v1/cart")));

        String ana = token("ana@example.com");
        CartController.CartResponse anaCart = ownCart(ana);
        assertNotNull(anaCart.id());
        assertEquals(anaCart.id(), ownCart(ana).id());

        String beto = token("beto@example.com");
        assertEquals(403, statusOf(http.get()
                .uri("/api/v1/carts/{id}", anaCart.id())
                .header("Authorization", "Bearer " + beto)));
        assertEquals(401, statusOf(http.get().uri("/api/v1/carts/{id}", anaCart.id())));
        assertEquals(200, statusOf(http.get()
                .uri("/api/v1/carts/{id}", anaCart.id())
                .header("Authorization", "Bearer " + ana)));

        assertEquals(401, statusOf(http.post()
                .uri("/api/v1/carts/{id}/items", anaCart.id())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("offerId", "offer-1", "quantity", 1))));
        assertEquals(403, statusOf(http.post()
                .uri("/api/v1/carts/{id}/items", anaCart.id())
                .header("Authorization", "Bearer " + beto)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("offerId", "offer-1", "quantity", 1))));
    }

    @Test
    void mergesGuestCartIntoBuyerCart() {
        String ana = token("ana@example.com");
        CartController.CartResponse anaCart = ownCart(ana);
        addItemAs(anaCart.id(), "offer-1", 1, ana);

        String guestId = createCart().id();
        addItem(guestId, "offer-1", 2);
        addItem(guestId, "offer-2", 1);

        CartController.CartResponse merged = http.post()
                .uri("/api/v1/carts/{id}/merge", guestId)
                .header("Authorization", "Bearer " + ana)
                .retrieve().body(CartController.CartResponse.class);

        assertEquals(anaCart.id(), merged.id());
        assertEquals(2, merged.items().size());
        assertEquals(3, quantityOf(merged, "offer-1"));
        assertEquals(1, quantityOf(merged, "offer-2"));
        assertEquals(0, merged.total().compareTo(new BigDecimal("350000")));

        assertEquals(404, statusOf(http.get().uri("/api/v1/carts/{id}", guestId)));

        String otherGuest = createCart().id();
        assertEquals(401, statusOf(http.post().uri("/api/v1/carts/{id}/merge", otherGuest)));
        assertEquals(404, statusOf(http.post()
                .uri("/api/v1/carts/{id}/merge", "no-existe")
                .header("Authorization", "Bearer " + ana)));
    }

    @Test
    void replacesOwnCartAndClearsPreviousItems() {
        String ana = token("ana-replace@example.com");
        CartController.CartResponse original = ownCart(ana);
        addItemAs(original.id(), "offer-1", 1, ana);

        CartController.CartResponse replaced = replaceOwn(ana,
                new CartController.AddItemRequest("offer-2", 2));
        assertEquals(original.id(), replaced.id());
        assertEquals(1, replaced.items().size());
        assertEquals("offer-2", replaced.items().get(0).offerId());
        assertEquals(2, replaced.items().get(0).quantity());
        assertEquals(0, replaced.total().compareTo(new BigDecimal("100000")));

        // repetir la misma conversión es idempotente
        CartController.CartResponse again = replaceOwn(ana,
                new CartController.AddItemRequest("offer-2", 2));
        assertEquals(replaced.id(), again.id());
        assertEquals(1, again.items().size());
        assertEquals(2, again.items().get(0).quantity());
    }

    @Test
    void invalidReplacementLeavesCartUntouched() {
        String beto = token("beto-replace@example.com");
        CartController.CartResponse cart = ownCart(beto);
        addItemAs(cart.id(), "offer-1", 1, beto);

        assertEquals(409, replaceOwnStatus(beto,
                new CartController.AddItemRequest("offer-1", 1),
                new CartController.AddItemRequest("offer-zero", 1)));
        assertEquals(404, replaceOwnStatus(beto,
                new CartController.AddItemRequest("no-existe", 1)));
        assertEquals(400, replaceOwnStatus(beto,
                new CartController.AddItemRequest("offer-1", 0)));
        assertEquals(400, replaceOwnStatus(beto));

        CartController.CartResponse unchanged = ownCart(beto);
        assertEquals(cart.id(), unchanged.id());
        assertEquals(1, unchanged.items().size());
        assertEquals("offer-1", unchanged.items().get(0).offerId());
        assertEquals(1, unchanged.items().get(0).quantity());
    }

    @Test
    void replacementRequiresToken() {
        int status = http.put()
                .uri("/api/v1/carts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CartController.ReplaceCartRequest(List.of(
                        new CartController.AddItemRequest("offer-1", 1))))
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(401, status);
    }

    private CartController.CartResponse replaceOwn(String token,
                                                   CartController.AddItemRequest... items) {
        return http.put()
                .uri("/api/v1/carts")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CartController.ReplaceCartRequest(List.of(items)))
                .retrieve().body(CartController.CartResponse.class);
    }

    private int replaceOwnStatus(String token, CartController.AddItemRequest... items) {
        return http.put()
                .uri("/api/v1/carts")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CartController.ReplaceCartRequest(List.of(items)))
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private int quantityOf(CartController.CartResponse cart, String offerId) {
        return cart.items().stream()
                .filter(item -> item.offerId().equals(offerId))
                .findFirst().orElseThrow().quantity();
    }

    private CartController.CartResponse ownCart(String token) {
        return http.get()
                .uri("/api/v1/cart")
                .header("Authorization", "Bearer " + token)
                .retrieve().body(CartController.CartResponse.class);
    }

    @Test
    void rejectsInvalidBearerEvenOnPublicRoutes() {
        String cartId = createCart().id();

        assertEquals(401, statusOf(http.get()
                .uri("/api/v1/carts/{id}", cartId)
                .header("Authorization", "Bearer no-es-un-jwt")));
        assertEquals(401, statusOf(http.get()
                .uri("/api/v1/carts/{id}", cartId)
                .header("Authorization", "Bearer " + expiredToken("ana@example.com"))));
    }

    private String expiredToken(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", "BUYER")
                .issuedAt(Date.from(now.minusSeconds(7200)))
                .expiration(Date.from(now.minusSeconds(3600)))
                .signWith(key)
                .compact();
    }

    private int statusOf(RestClient.RequestHeadersSpec<?> request) {
        return request.exchange((req, res) -> res.getStatusCode().value());
    }

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", "BUYER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }

    private void addItemAs(String cartId, String offerId, int quantity, String token) {
        http.post()
                .uri("/api/v1/carts/{id}/items", cartId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("offerId", offerId, "quantity", quantity))
                .retrieve().toBodilessEntity();
    }

    private CartController.CartResponse createCart() {
        return http.post().uri("/api/v1/carts")
                .retrieve().body(CartController.CartResponse.class);
    }

    private CartController.CartResponse addItem(String cartId, String offerId, int quantity) {
        return http.post()
                .uri("/api/v1/carts/{id}/items", cartId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("offerId", offerId, "quantity", quantity))
                .retrieve().body(CartController.CartResponse.class);
    }

    private int addItemStatus(String cartId, String offerId, int quantity) {
        return http.post()
                .uri("/api/v1/carts/{id}/items", cartId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("offerId", offerId, "quantity", quantity))
                .exchange((request, response) -> response.getStatusCode().value());
    }
}
