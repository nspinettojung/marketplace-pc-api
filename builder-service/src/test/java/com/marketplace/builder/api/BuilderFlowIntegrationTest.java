package com.marketplace.builder.api;

import com.marketplace.builder.cart.CartClient;
import com.marketplace.builder.cart.CartConflictException;
import com.marketplace.builder.cart.CartLine;
import com.marketplace.builder.cart.CartSnapshot;
import com.marketplace.builder.catalog.CatalogClient;
import com.marketplace.builder.catalog.CatalogComponent;
import com.marketplace.builder.catalog.ComponentNotFoundException;
import com.marketplace.builder.compatibility.CompatibilityClient;
import com.marketplace.builder.compatibility.Issue;
import com.marketplace.builder.compatibility.RamSelection;
import com.marketplace.builder.compatibility.ValidationResult;
import com.marketplace.builder.repository.BuildRepository;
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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BuilderFlowIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    FakeCatalog catalog;
    @Autowired
    FakeCompatibility compatibility;
    @Autowired
    FakeCart cart;
    @Autowired
    BuildRepository builds;
    @Value("${jwt.secret}")
    String jwtSecret;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeCatalog catalogClient() {
            return new FakeCatalog();
        }

        @Bean
        @Primary
        FakeCompatibility compatibilityClient() {
            return new FakeCompatibility();
        }

        @Bean
        @Primary
        FakeCart cartClient() {
            return new FakeCart();
        }
    }

    static class FakeCatalog implements CatalogClient {

        private final Map<String, CatalogComponent> components = new LinkedHashMap<>();
        private RuntimeException failure;

        @Override
        public CatalogComponent findComponent(String componentId) {
            if (failure != null) {
                throw failure;
            }
            CatalogComponent component = components.get(componentId);
            if (component == null) {
                throw new ComponentNotFoundException(componentId);
            }
            return component;
        }

        void put(CatalogComponent component) {
            components.put(component.id(), component);
        }

        void failWith(RuntimeException exception) {
            this.failure = exception;
        }

        void reset() {
            components.clear();
            failure = null;
        }
    }

    static class FakeCompatibility implements CompatibilityClient {

        record Call(String cpuId, String motherboardId, List<RamSelection> rams) {
        }

        private final List<Call> calls = new ArrayList<>();
        private ValidationResult next = new ValidationResult("v1", true, List.of());
        private RuntimeException failure;

        @Override
        public ValidationResult validate(String cpuId, String motherboardId, List<RamSelection> rams) {
            calls.add(new Call(cpuId, motherboardId, rams));
            if (failure != null) {
                throw failure;
            }
            return next;
        }

        void respond(ValidationResult result) {
            this.next = result;
        }

        void failWith(RuntimeException exception) {
            this.failure = exception;
        }

        void reset() {
            calls.clear();
            next = new ValidationResult("v1", true, List.of());
            failure = null;
        }
    }

    static class FakeCart implements CartClient {

        record Call(String authorization, List<CartLine> lines) {
        }

        private final List<Call> calls = new ArrayList<>();
        private RuntimeException failure;
        private CartSnapshot next = new CartSnapshot("cart-1", List.of(), BigDecimal.ZERO);

        @Override
        public CartSnapshot replaceCart(String authorization, List<CartLine> lines) {
            calls.add(new Call(authorization, List.copyOf(lines)));
            if (failure != null) {
                throw failure;
            }
            return next;
        }

        void respond(CartSnapshot snapshot) {
            this.next = snapshot;
        }

        void failWith(RuntimeException exception) {
            this.failure = exception;
        }

        void reset() {
            calls.clear();
            failure = null;
            next = new CartSnapshot("cart-1", List.of(), BigDecimal.ZERO);
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        builds.deleteAll();
        catalog.reset();
        compatibility.reset();
        cart.reset();
        seedCatalog();
    }

    @Test
    void createsBuildAndReturnsPricePowerAndValidation() {
        RawResponse response = postBuild("ana@example.com", baseBuild());

        assertEquals(201, response.status());
        assertTrue(response.body().contains("\"name\":\"Mi PC\""));
        assertTrue(response.body().contains("\"visibility\":\"PRIVATE\""));
        assertTrue(response.body().contains("\"rulesVersion\":\"v1\""));
        assertTrue(response.body().contains("\"valid\":true"));
        assertTrue(response.body().contains("\"estimatedPowerW\":350"));
        assertTrue(response.body().contains("\"recommendedPsuW\":450"));
        assertTrue(response.body().contains("\"complete\":true"));
        assertTrue(response.body().contains("\"totalArs\":1700000"));
        assertEquals(1, compatibility.calls.size());
    }

    @Test
    void listsOnlyOwnBuilds() {
        postBuild("ana@example.com", baseBuild());
        postBuild("otra@example.com", baseBuild().replace("Mi PC", "Otra PC"));

        RawResponse response = get("/api/v1/builds", token("ana@example.com"));

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"name\":\"Mi PC\""));
        assertFalse(response.body().contains("Otra PC"));
    }

    @Test
    void updatesAndDuplicatesBuild() {
        String id = id(postBuild("ana@example.com", baseBuild()));

        RawResponse updated = putBuild(id, "ana@example.com",
                json("Mi PC editada", "cpu-1", "mobo-1", ram("ram-1", 2), "gpu-1", "psu-1"));
        assertEquals(200, updated.status());
        assertTrue(updated.body().contains("\"name\":\"Mi PC editada\""));

        RawResponse copy = post("/api/v1/builds/" + id + "/duplicate", null, token("ana@example.com"));
        assertEquals(201, copy.status());
        assertTrue(copy.body().contains("\"name\":\"Mi PC editada (copia)\""));
        String copyId = id(copy);
        assertNotEquals(id, copyId);

        RawResponse list = get("/api/v1/builds", token("ana@example.com"));
        assertTrue(list.body().contains("\"id\":\"" + id + "\""));
        assertTrue(list.body().contains("\"id\":\"" + copyId + "\""));
    }

    @Test
    void savesBuildWithCompatibilityErrorButBlocksCartConversion() {
        compatibility.respond(new ValidationResult("v1", false,
                List.of(new Issue("ERROR", "CPU_MOBO_SOCKET_MISMATCH",
                        List.of("cpu-1", "mobo-1"), "Socket incompatible"))));

        RawResponse created = postBuild("ana@example.com", baseBuild());
        assertEquals(201, created.status());
        assertTrue(created.body().contains("\"valid\":false"));
        assertTrue(created.body().contains("CPU_MOBO_SOCKET_MISMATCH"));

        String id = id(created);
        RawResponse convert = post("/api/v1/builds/" + id + "/cart?strategy=CHEAPEST", null,
                token("ana@example.com"));
        assertEquals(409, convert.status());
        assertTrue(convert.body().contains("errores de compatibilidad"));
        assertTrue(cart.calls.isEmpty());
    }

    @Test
    void savesWarningBuildAndCanConvertIt() {
        compatibility.respond(new ValidationResult("v1", true,
                List.of(new Issue("WARNING", "CPU_MOBO_BIOS_UPDATE",
                        List.of("cpu-1", "mobo-1"), "Requiere BIOS"))));
        cart.respond(new CartSnapshot("cart-9", List.of(), new BigDecimal("1700000")));

        RawResponse created = postBuild("ana@example.com", baseBuild());
        assertEquals(201, created.status());
        assertTrue(created.body().contains("\"valid\":true"));
        assertTrue(created.body().contains("CPU_MOBO_BIOS_UPDATE"));

        RawResponse convert = post("/api/v1/builds/" + id(created) + "/cart?strategy=CHEAPEST", null,
                token("ana@example.com"));
        assertEquals(200, convert.status());
        assertEquals(1, cart.calls.size());
    }

    @Test
    void recalculatesPriceOnReadAndMarksIncompleteWhenOfferMissing() {
        String id = id(postBuild("ana@example.com", baseBuild()));

        catalog.put(component("gpu-1", "RTX 5070", "GPU",
                Map.of("tdp_w", "200"),
                List.of(new CatalogComponent.OfferDetail("offer-gpu", "seller-2", new BigDecimal("950000"), 1))));

        RawResponse detail = get("/api/v1/builds/" + id, token("ana@example.com"));
        assertEquals(200, detail.status());
        assertTrue(detail.body().contains("\"totalArs\":1750000"));
        assertTrue(detail.body().contains("\"complete\":true"));

        catalog.put(component("gpu-1", "RTX 5070", "GPU",
                Map.of("tdp_w", "200"), List.of()));
        RawResponse missing = get("/api/v1/builds/" + id, token("ana@example.com"));
        assertEquals(200, missing.status());
        assertTrue(missing.body().contains("\"complete\":false"));
        assertTrue(missing.body().contains("\"missingProductIds\":[\"gpu-1\"]"));
    }

    @Test
    void warnsWhenSelectedPsuIsInsufficient() {
        RawResponse response = postBuild("ana@example.com",
                json("Mi PC", "cpu-1", "mobo-1", ram("ram-1", 2), "gpu-1", "psu-weak"));

        assertEquals(201, response.status());
        assertTrue(response.body().contains("\"recommendedPsuW\":450"));
        assertTrue(response.body().contains("PSU_INSUFFICIENT_WATTAGE"));
        assertTrue(response.body().contains("\"valid\":true"));
    }

    @Test
    void rejectsInvalidBearerEvenOnPublicSharedBuild() {
        RawResponse response = get("/api/v1/builds/shared/nope", "no-es-un-jwt");
        assertEquals(401, response.status());
    }

    @Test
    void sharesBuildPubliclyAndKeepsPrivateBuildsHidden() {
        String id = id(postBuild("ana@example.com", baseBuild()));

        RawResponse privateShare = get("/api/v1/builds/shared/nope", null);
        assertEquals(404, privateShare.status());

        RawResponse visibility = patch("/api/v1/builds/" + id + "/visibility",
                "{\"visibility\":\"PUBLIC\"}", token("ana@example.com"));
        assertEquals(200, visibility.status());
        String shareToken = field(visibility.body(), "shareToken");
        assertNotNull(shareToken);
        assertFalse(shareToken.isBlank());

        RawResponse shared = get("/api/v1/builds/shared/" + shareToken, null);
        assertEquals(200, shared.status());
        assertTrue(shared.body().contains("\"name\":\"Mi PC\""));
        assertTrue(shared.body().contains("\"totalArs\":1700000"));

        RawResponse privateAgain = patch("/api/v1/builds/" + id + "/visibility",
                "{\"visibility\":\"PRIVATE\"}", token("ana@example.com"));
        assertEquals(200, privateAgain.status());
        assertEquals(shareToken, field(privateAgain.body(), "shareToken"));
        assertEquals(404, get("/api/v1/builds/shared/" + shareToken, null).status());

        RawResponse publicAgain = patch("/api/v1/builds/" + id + "/visibility",
                "{\"visibility\":\"PUBLIC\"}", token("ana@example.com"));
        assertEquals(200, publicAgain.status());
        assertEquals(shareToken, field(publicAgain.body(), "shareToken"));

        RawResponse owner = get("/api/v1/builds/" + id, token("ana@example.com"));
        assertTrue(owner.body().contains("\"shareToken\":\"" + shareToken + "\""));
    }

    @Test
    void convertsToCartWithCheapestStrategy() {
        cart.respond(new CartSnapshot("cart-1",
                List.of(new CartSnapshot.Item("offer-cpu", "cpu-1", "Ryzen 5", "seller-1",
                        new BigDecimal("200000"), 1, new BigDecimal("200000"))),
                new BigDecimal("750000")));
        String id = id(postBuild("ana@example.com", baseBuild()));

        RawResponse response = post("/api/v1/builds/" + id + "/cart?strategy=CHEAPEST", null,
                token("ana@example.com"));

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"id\":\"cart-1\""));
        assertEquals(1, cart.calls.size());
        List<CartLine> lines = cart.calls.getFirst().lines();
        assertEquals(5, lines.size());
        assertEquals("offer-cpu", lines.get(0).offerId());
        assertEquals("offer-mobo", lines.get(1).offerId());
        assertEquals("offer-ram", lines.get(2).offerId());
        assertEquals(2, lines.get(2).quantity());
        assertEquals("offer-gpu", lines.get(3).offerId());
        assertEquals("offer-psu", lines.get(4).offerId());
        assertTrue(cart.calls.getFirst().authorization().startsWith("Bearer "));
    }

    @Test
    void convertsToCartWithSingleSellerStrategy() {
        catalog.put(component("cpu-1", "Ryzen 5", "CPU",
                Map.of("socket", "AM5", "series", "Ryzen 7000", "tdp_w", "65"),
                List.of(new CatalogComponent.OfferDetail("offer-cpu-s2", "seller-2", new BigDecimal("210000"), 5),
                        new CatalogComponent.OfferDetail("offer-cpu-s1", "seller-1", new BigDecimal("200000"), 5))));
        catalog.put(component("mobo-1", "B650", "MOTHERBOARD",
                Map.of("socket", "AM5", "supported_cpu_series", "Ryzen 7000", "bios_supports_series", "Ryzen 7000",
                        "memory_type", "DDR5", "memory_slots", "4", "max_memory_gb", "128", "max_memory_speed_mhz", "6400"),
                List.of(new CatalogComponent.OfferDetail("offer-mobo-s2", "seller-2", new BigDecimal("260000"), 5))));
        catalog.put(component("ram-1", "DDR5 16GB", "RAM",
                Map.of("memory_type", "DDR5", "modules", "1", "capacity_gb", "16", "speed_mhz", "6000"),
                List.of(new CatalogComponent.OfferDetail("offer-ram-s2", "seller-2", new BigDecimal("90000"), 10),
                        new CatalogComponent.OfferDetail("offer-ram-s1", "seller-1", new BigDecimal("80000"), 10))));
        catalog.put(component("gpu-1", "RTX 5070", "GPU",
                Map.of("tdp_w", "200"),
                List.of(new CatalogComponent.OfferDetail("offer-gpu-s2", "seller-2", new BigDecimal("950000"), 2))));

        String id = id(postBuild("ana@example.com", json("Mi PC", "cpu-1", "mobo-1", ram("ram-1", 2), "gpu-1", null)));

        RawResponse response = post("/api/v1/builds/" + id + "/cart?strategy=SINGLE_SELLER", null,
                token("ana@example.com"));

        assertEquals(200, response.status());
        List<CartLine> lines = cart.calls.getFirst().lines();
        assertTrue(lines.stream().allMatch(line -> line.offerId().endsWith("-s2")));
    }

    @Test
    void rejectsSingleSellerWhenNoCommonSeller() {
        catalog.put(component("cpu-1", "Ryzen 5", "CPU",
                Map.of("socket", "AM5", "series", "Ryzen 7000", "tdp_w", "65"),
                List.of(new CatalogComponent.OfferDetail("offer-cpu-s1", "seller-1", new BigDecimal("200000"), 5))));
        catalog.put(component("mobo-1", "B650", "MOTHERBOARD",
                Map.of("socket", "AM5", "supported_cpu_series", "Ryzen 7000", "bios_supports_series", "Ryzen 7000",
                        "memory_type", "DDR5", "memory_slots", "4", "max_memory_gb", "128", "max_memory_speed_mhz", "6400"),
                List.of(new CatalogComponent.OfferDetail("offer-mobo-s2", "seller-2", new BigDecimal("250000"), 5))));

        String id = id(postBuild("ana@example.com", json("Mi PC", "cpu-1", "mobo-1", "[]", null, null)));

        RawResponse response = post("/api/v1/builds/" + id + "/cart?strategy=SINGLE_SELLER", null,
                token("ana@example.com"));

        assertEquals(409, response.status());
        assertTrue(response.body().contains("no hay un vendedor"));
    }

    @Test
    void rejectsConversionWhenPricingIsIncomplete() {
        catalog.put(component("gpu-1", "RTX 5070", "GPU", Map.of("tdp_w", "200"), List.of()));
        String id = id(postBuild("ana@example.com", baseBuild()));

        RawResponse response = post("/api/v1/builds/" + id + "/cart?strategy=CHEAPEST", null,
                token("ana@example.com"));

        assertEquals(409, response.status());
        assertTrue(response.body().contains("sin oferta disponible"));
    }

    @Test
    void rejectsInvalidBuildsAndWrongCategories() {
        RawResponse missing = postBuild("ana@example.com", json("", "cpu-1", "mobo-1", ram("ram-1", 2), null, null));
        assertEquals(400, missing.status());

        RawResponse wrongCategory = postBuild("ana@example.com",
                json("Mi PC", "ram-1", "mobo-1", ram("ram-1", 1), null, null));
        assertEquals(400, wrongCategory.status());
        assertTrue(wrongCategory.body().contains("categoría CPU"));

        RawResponse duplicateRam = postBuild("ana@example.com",
                json("Mi PC", "cpu-1", "mobo-1", "[" + ram("ram-1", 1) + "," + ram("ram-1", 1) + "]", null, null));
        assertEquals(400, duplicateRam.status());
        assertTrue(duplicateRam.body().contains("duplicada"));

        RawResponse longName = postBuild("ana@example.com",
                json("N".repeat(121), "cpu-1", "mobo-1", ram("ram-1", 1), null, null));
        assertEquals(400, longName.status());

        RawResponse zeroQuantity = postBuild("ana@example.com",
                json("Mi PC", "cpu-1", "mobo-1", ram("ram-1", 0), null, null));
        assertEquals(400, zeroQuantity.status());

        RawResponse hugeQuantity = postBuild("ana@example.com",
                json("Mi PC", "cpu-1", "mobo-1", ram("ram-1", 1000), null, null));
        assertEquals(400, hugeQuantity.status());

        RawResponse invalidId = postBuild("ana@example.com",
                json("Mi PC", "cpu 1", "mobo-1", ram("ram-1", 1), null, null));
        assertEquals(400, invalidId.status());

        StringBuilder manyRams = new StringBuilder("[");
        for (int index = 0; index < 21; index++) {
            if (index > 0) {
                manyRams.append(',');
            }
            manyRams.append(ram("ram-" + index, 1));
        }
        manyRams.append(']');
        RawResponse tooManyRams = postBuild("ana@example.com",
                json("Mi PC", "cpu-1", "mobo-1", manyRams.toString(), null, null));
        assertEquals(400, tooManyRams.status());
        assertTrue(tooManyRams.body().contains("20"));
    }

    @Test
    void protectsOwnershipAndRequiresAuth() {
        String id = id(postBuild("ana@example.com", baseBuild()));

        RawResponse noAuth = get("/api/v1/builds", null);
        assertEquals(401, noAuth.status());

        RawResponse other = get("/api/v1/builds/" + id, token("otra@example.com"));
        assertEquals(403, other.status());
    }

    @Test
    void mapsUpstreamFailures() {
        catalog.failWith(new com.marketplace.builder.catalog.CatalogUnavailableException());
        RawResponse unavailable = postBuild("ana@example.com", baseBuild());
        assertEquals(502, unavailable.status());

        catalog.reset();
        seedCatalog();
        compatibility.failWith(new com.marketplace.builder.compatibility.CompatibilityUnavailableException());
        RawResponse compatDown = postBuild("ana@example.com", baseBuild());
        assertEquals(502, compatDown.status());

        compatibility.reset();
        cart.failWith(new CartConflictException("sin stock"));
        String id = id(postBuild("ana@example.com", baseBuild()));
        RawResponse cartConflict = post("/api/v1/builds/" + id + "/cart?strategy=CHEAPEST", null,
                token("ana@example.com"));
        assertEquals(409, cartConflict.status());
    }

    @Test
    void usesNextOfferWhenCheapestDoesNotHaveEnoughStock() {
        catalog.put(component("ram-1", "DDR5 16GB", "RAM",
                Map.of("memory_type", "DDR5", "modules", "1", "capacity_gb", "16", "speed_mhz", "6000"),
                List.of(new CatalogComponent.OfferDetail("offer-ram-cheap", "seller-1",
                                new BigDecimal("90000"), 1),
                        new CatalogComponent.OfferDetail("offer-ram-next", "seller-2",
                                new BigDecimal("120000"), 10))));

        RawResponse created = postBuild("ana@example.com", baseBuild());
        assertEquals(201, created.status());
        assertTrue(created.body().contains("\"totalArs\":1740000"));
        assertTrue(created.body().contains("\"offerId\":\"offer-ram-next\""));
        assertFalse(created.body().contains("\"offerId\":\"offer-ram-cheap\""));
    }

    @Test
    void computesPowerForPartialBuildWithoutGpuOrPsu() {
        RawResponse response = postBuild("ana@example.com",
                json("Mi PC", "cpu-1", "mobo-1", ram("ram-1", 2), null, null));

        assertEquals(201, response.status());
        assertTrue(response.body().contains("\"estimatedPowerW\":150"));
        assertTrue(response.body().contains("\"recommendedPsuW\":200"));
        assertTrue(response.body().contains("\"totalArs\":650000"));
        assertFalse(response.body().contains("PSU_INSUFFICIENT_WATTAGE"));
    }

    @Test
    void returnsNotFoundForUnknownComponentsAndBuilds() {
        RawResponse unknownComponent = postBuild("ana@example.com",
                json("Mi PC", "no-existe", "mobo-1", ram("ram-1", 1), null, null));
        assertEquals(404, unknownComponent.status());
        assertTrue(unknownComponent.body().contains("no-existe"));

        RawResponse unknownBuild = get("/api/v1/builds/build-inexistente", token("ana@example.com"));
        assertEquals(404, unknownBuild.status());
    }

    @Test
    void rejectsInvalidVisibilityAndStrategy() {
        String id = id(postBuild("ana@example.com", baseBuild()));

        RawResponse visibility = patch("/api/v1/builds/" + id + "/visibility",
                "{\"visibility\":\"FRIENDS\"}", token("ana@example.com"));
        assertEquals(400, visibility.status());
        assertTrue(visibility.body().contains("PRIVATE o PUBLIC"));

        RawResponse strategy = post("/api/v1/builds/" + id + "/cart?strategy=FASTEST", null,
                token("ana@example.com"));
        assertEquals(400, strategy.status());
        assertTrue(strategy.body().contains("CHEAPEST o SINGLE_SELLER"));
    }

    @Test
    void duplicateStaysIndependentFromSource() {
        String sourceId = id(postBuild("ana@example.com", baseBuild()));
        String copyId = id(post("/api/v1/builds/" + sourceId + "/duplicate", null,
                token("ana@example.com")));

        RawResponse updated = putBuild(copyId, "ana@example.com",
                json("Copia editada", "cpu-1", "mobo-1", ram("ram-1", 1), null, null));
        assertEquals(200, updated.status());

        RawResponse source = get("/api/v1/builds/" + sourceId, token("ana@example.com"));
        assertTrue(source.body().contains("\"name\":\"Mi PC\""));
        assertTrue(source.body().contains("\"gpuId\":\"gpu-1\""));
    }

    @Test
    void reportsCartAndCompatibilityFailures() {
        cart.failWith(new com.marketplace.builder.cart.CartUnavailableException());
        String id = id(postBuild("ana@example.com", baseBuild()));
        RawResponse cartDown = post("/api/v1/builds/" + id + "/cart?strategy=CHEAPEST", null,
                token("ana@example.com"));
        assertEquals(502, cartDown.status());

        compatibility.failWith(new com.marketplace.builder.service.InvalidBuildException(
                "faltan atributos en cpu-1: series"));
        RawResponse bad = postBuild("ana@example.com", baseBuild());
        assertEquals(400, bad.status());
        assertTrue(bad.body().contains("faltan atributos"));
    }

    private void seedCatalog() {
        catalog.put(component("cpu-1", "Ryzen 5", "CPU",
                Map.of("socket", "AM5", "series", "Ryzen 7000", "tdp_w", "65"),
                List.of(new CatalogComponent.OfferDetail("offer-cpu", "seller-1", new BigDecimal("200000"), 5))));
        catalog.put(component("mobo-1", "B650", "MOTHERBOARD",
                Map.of("socket", "AM5", "supported_cpu_series", "Ryzen 7000", "bios_supports_series", "Ryzen 7000",
                        "memory_type", "DDR5", "memory_slots", "4", "max_memory_gb", "128", "max_memory_speed_mhz", "6400"),
                List.of(new CatalogComponent.OfferDetail("offer-mobo", "seller-1", new BigDecimal("250000"), 5))));
        catalog.put(component("ram-1", "DDR5 16GB", "RAM",
                Map.of("memory_type", "DDR5", "modules", "1", "capacity_gb", "16", "speed_mhz", "6000"),
                List.of(new CatalogComponent.OfferDetail("offer-ram", "seller-1", new BigDecimal("100000"), 10))));
        catalog.put(component("gpu-1", "RTX 5070", "GPU",
                Map.of("tdp_w", "200"),
                List.of(new CatalogComponent.OfferDetail("offer-gpu", "seller-1", new BigDecimal("900000"), 3))));
        catalog.put(component("psu-1", "PSU 750W", "PSU",
                Map.of("wattage", "750"),
                List.of(new CatalogComponent.OfferDetail("offer-psu", "seller-1", new BigDecimal("150000"), 4))));
        catalog.put(component("psu-weak", "PSU 300W", "PSU",
                Map.of("wattage", "300"),
                List.of(new CatalogComponent.OfferDetail("offer-psu-weak", "seller-1", new BigDecimal("90000"), 4))));
    }

    private CatalogComponent component(String id, String name, String category,
                                       Map<String, String> specs,
                                       List<CatalogComponent.OfferDetail> offers) {
        return new CatalogComponent(id, name, category, specs, offers);
    }

    private String baseBuild() {
        return json("Mi PC", "cpu-1", "mobo-1", ram("ram-1", 2), "gpu-1", "psu-1");
    }

    private String ram(String productId, int quantity) {
        return "{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}";
    }

    private String json(String name, String cpuId, String motherboardId, String rams,
                        String gpuId, String psuId) {
        return "{"
                + "\"name\":\"" + name + "\","
                + "\"cpuId\":\"" + cpuId + "\","
                + "\"motherboardId\":\"" + motherboardId + "\","
                + "\"rams\":" + (rams.startsWith("[") ? rams : "[" + rams + "]") + ","
                + "\"gpuId\":" + (gpuId == null ? "null" : "\"" + gpuId + "\"") + ","
                + "\"psuId\":" + (psuId == null ? "null" : "\"" + psuId + "\"")
                + "}";
    }

    private RawResponse postBuild(String email, String body) {
        return post("/api/v1/builds", body, token(email));
    }

    private RawResponse putBuild(String id, String email, String body) {
        return put("/api/v1/builds/" + id, body, token(email));
    }

    private RawResponse post(String path, String body, String token) {
        return exchange("POST", path, body, token);
    }

    private RawResponse put(String path, String body, String token) {
        return exchange("PUT", path, body, token);
    }

    private RawResponse patch(String path, String body, String token) {
        return exchange("PATCH", path, body, token);
    }

    private RawResponse get(String path, String token) {
        return exchange("GET", path, null, token);
    }

    private RawResponse exchange(String method, String path, String body, String token) {
        RestClient.RequestBodySpec spec = http.method(org.springframework.http.HttpMethod.valueOf(method))
                .uri(path);
        if (token != null) {
            spec = spec.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return spec.exchange((request, response) -> {
            byte[] bytes = response.getBody().readAllBytes();
            String responseBody = bytes.length == 0 ? "" : new String(bytes, StandardCharsets.UTF_8);
            return new RawResponse(response.getStatusCode().value(), responseBody);
        });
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

    record RawResponse(int status, String body) {
    }
}
