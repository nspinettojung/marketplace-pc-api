package com.marketplace.gateway;

import com.marketplace.security.CorrelationIds;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GatewayIntegrationTest {

    private static final RecordingStub STUB = new RecordingStub();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void downstreamUris(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + STUB.port();
        registry.add("gateway.services.identity.uri", () -> base);
        registry.add("gateway.services.catalog.uri", () -> base);
        registry.add("gateway.services.cart.uri", () -> base);
        registry.add("gateway.services.order.uri", () -> base);
        registry.add("gateway.services.payment.uri", () -> base);
        registry.add("gateway.services.inventory.uri", () -> base);
        registry.add("gateway.services.seller.uri", () -> base);
        registry.add("gateway.services.compatibility.uri", () -> base);
        registry.add("gateway.services.builder.uri", () -> base);
        registry.add("gateway.services.shipping.uri", () -> base);
        registry.add("gateway.services.review.uri", () -> base);
        registry.add("gateway.services.invoicing.uri", () -> base);
        registry.add("gateway.services.backoffice.uri", () -> base);
        registry.add("gateway.rate-limit.rps", () -> "1000");
        registry.add("gateway.rate-limit.burst", () -> "1000");
        registry.add("gateway.request.max-size", () -> "1KB");
    }

    @AfterAll
    static void stopStub() {
        STUB.close();
    }

    @BeforeEach
    void clearRecords() {
        STUB.drain();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "/api/v1/auth/login, identity",
            "/api/v1/catalog/products, catalog",
            "/api/v1/cart, cart",
            "/api/v1/carts, cart",
            "/api/v1/orders, order",
            "/api/v1/payments, payment",
            "/api/v1/inventory/reservations, inventory",
            "/api/v1/sellers, seller",
            "/api/v1/compatibility/check, compatibility",
            "/api/v1/builds, builder",
            "/api/v1/shipping/quotes, shipping",
            "/api/v1/reviews, review",
            "/api/v1/invoices, invoicing",
            "/api/v1/backoffice/reports/summary, backoffice"
    })
    void routesEveryServicePrefix(String path, String service) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Gateway-Route", service));

        Recorded recorded = Objects.requireNonNull(STUB.awaitRecord(), "el downstream debe recibir la request");
        assertEquals(path, recorded.path());
    }

    @Test
    void propagatesAndReturnsTheCorrelationId() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/products")
                        .header(CorrelationIds.HEADER, "corr-gateway-123"))
                .andExpect(status().isOk())
                .andExpect(header().string(CorrelationIds.HEADER, "corr-gateway-123"));

        Recorded recorded = Objects.requireNonNull(STUB.awaitRecord(), "el downstream debe recibir la request");
        assertEquals("corr-gateway-123", recorded.header(CorrelationIds.HEADER));
    }

    @Test
    void answersCorsPreflightWithoutCallingDownstream() throws Exception {
        mockMvc.perform(options("/api/v1/catalog/products")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));

        assertEquals(0, STUB.pending());
    }

    @Test
    void rejectsAnOriginNotConfigured() throws Exception {
        mockMvc.perform(options("/api/v1/catalog/products")
                        .header("Origin", "http://malicioso.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsRequestsLargerThanTheConfiguredLimit() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("x".repeat(2048)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(header().exists("errorMessage"));
    }

    @Test
    void exposesHealthWithCorrelationId() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().exists(CorrelationIds.HEADER));
    }

    private record Recorded(String path, Map<String, String> headers) {
        String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }

    /**
     * Servidor HTTP mínimo que devuelve 200 y guarda la ruta y las cabeceras recibidas.
     */
    private static final class RecordingStub implements AutoCloseable {

        private final ServerSocket server;
        private final Thread thread;
        private final BlockingQueue<Recorded> records = new LinkedBlockingQueue<>();
        private volatile boolean running = true;

        private RecordingStub() {
            try {
                server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            } catch (IOException exception) {
                throw new IllegalStateException("no se pudo abrir el servidor de prueba", exception);
            }
            thread = new Thread(this::serve, "gateway-test-downstream");
            thread.setDaemon(true);
            thread.start();
        }

        private int port() {
            return server.getLocalPort();
        }

        private Recorded awaitRecord() throws InterruptedException {
            return records.poll(5, TimeUnit.SECONDS);
        }

        private int pending() {
            return records.size();
        }

        private void drain() {
            records.clear();
        }

        private void serve() {
            while (running) {
                try (Socket socket = server.accept()) {
                    handle(socket);
                } catch (IOException exception) {
                    if (running) {
                        thread.interrupt();
                    }
                }
            }
        }

        private void handle(Socket socket) throws IOException {
            socket.setSoTimeout(5000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String requestLine = reader.readLine();
            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                int separator = line.indexOf(':');
                if (separator > 0) {
                    headers.put(line.substring(0, separator).trim().toLowerCase(Locale.ROOT),
                            line.substring(separator + 1).trim());
                }
            }
            if (requestLine != null) {
                String[] parts = requestLine.split(" ");
                records.add(new Recorded(parts.length > 1 ? parts[1] : "", headers));
            }

            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            OutputStream output = socket.getOutputStream();
            output.write(("HTTP/1.1 200 OK\r\n"
                    + "Content-Type: application/json; charset=UTF-8\r\n"
                    + "Content-Length: " + body.length + "\r\n"
                    + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            output.write(body);
            output.flush();
        }

        @Override
        public void close() {
            running = false;
            try {
                server.close();
            } catch (IOException ignored) {
                // El hilo ya terminó.
            }
            try {
                thread.join(1000);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
