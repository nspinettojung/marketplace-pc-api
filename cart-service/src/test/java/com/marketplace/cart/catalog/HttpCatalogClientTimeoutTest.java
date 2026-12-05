package com.marketplace.cart.catalog;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifica que los clientes HTTP internos aborten cuando el servicio remoto
 * tarda más de lo configurado, en lugar de quedar colgados.
 */
class HttpCatalogClientTimeoutTest {

    @Test
    void abortsWhenCatalogDoesNotRespondInTime() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            Thread slow = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    InputStream in = socket.getInputStream();
                    in.read(new byte[1024]);
                    Thread.sleep(2000);
                    OutputStream out = socket.getOutputStream();
                    out.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n{}".getBytes(StandardCharsets.UTF_8));
                    out.flush();
                } catch (Exception ignored) {
                    // el cliente ya cortó la conexión
                }
            });
            slow.setDaemon(true);
            slow.start();

            HttpCatalogClient client = new HttpCatalogClient(
                    "http://localhost:" + server.getLocalPort(),
                    Duration.ofMillis(500), Duration.ofMillis(200));

            long started = System.nanoTime();
            assertThrows(RestClientException.class, () -> client.offer("offer-1"));
            long elapsedMillis = Duration.ofNanos(System.nanoTime() - started).toMillis();
            assertTrue(elapsedMillis < 1500,
                    "el cliente debió cortar por read-timeout, tardó " + elapsedMillis + " ms");
        }
    }
}
