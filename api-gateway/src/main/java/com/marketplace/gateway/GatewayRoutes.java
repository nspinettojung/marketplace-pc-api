package com.marketplace.gateway;

import com.marketplace.security.CorrelationIds;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import java.util.List;

import static org.springframework.cloud.gateway.server.mvc.filter.AfterFilterFunctions.addResponseHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.requestSize;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.path;

/**
 * Rutas públicas del marketplace. El gateway no valida JWT ni clave interna: cada
 * servicio sigue haciendo su propia defensa sobre la request propagada.
 */
@Configuration
public class GatewayRoutes {

    private final String maxRequestSize;
    private final List<ServiceRoute> serviceRoutes;

    public GatewayRoutes(
            GatewaySettings settings,
            @Value("${gateway.services.identity.uri}") String identityUri,
            @Value("${gateway.services.catalog.uri}") String catalogUri,
            @Value("${gateway.services.cart.uri}") String cartUri,
            @Value("${gateway.services.order.uri}") String orderUri,
            @Value("${gateway.services.payment.uri}") String paymentUri,
            @Value("${gateway.services.inventory.uri}") String inventoryUri,
            @Value("${gateway.services.seller.uri}") String sellerUri,
            @Value("${gateway.services.compatibility.uri}") String compatibilityUri,
            @Value("${gateway.services.builder.uri}") String builderUri,
            @Value("${gateway.services.shipping.uri}") String shippingUri,
            @Value("${gateway.services.review.uri}") String reviewUri,
            @Value("${gateway.services.invoicing.uri}") String invoicingUri,
            @Value("${gateway.services.backoffice.uri}") String backofficeUri) {
        this.maxRequestSize = settings.maxRequestSize();
        this.serviceRoutes = List.of(
                new ServiceRoute("identity", path("/api/v1/auth/**", "/api/v1/me"), identityUri),
                new ServiceRoute("catalog", path("/api/v1/catalog/**"), catalogUri),
                new ServiceRoute("cart", path("/api/v1/cart/**", "/api/v1/carts/**"), cartUri),
                new ServiceRoute("order", path("/api/v1/orders/**"), orderUri),
                new ServiceRoute("payment", path("/api/v1/payments/**"), paymentUri),
                new ServiceRoute("inventory", path("/api/v1/inventory/**"), inventoryUri),
                new ServiceRoute("seller", path("/api/v1/sellers/**"), sellerUri),
                new ServiceRoute("compatibility", path("/api/v1/compatibility/**"), compatibilityUri),
                new ServiceRoute("builder", path("/api/v1/builds/**"), builderUri),
                new ServiceRoute("shipping", path("/api/v1/shipping/**"), shippingUri),
                new ServiceRoute("review", path("/api/v1/reviews/**"), reviewUri),
                new ServiceRoute("invoicing", path("/api/v1/invoices/**"), invoicingUri),
                new ServiceRoute("backoffice", path("/api/v1/backoffice/**"), backofficeUri));
    }

    @Bean
    RouterFunction<ServerResponse> apiRoutes() {
        RouterFunction<ServerResponse> routes = null;
        for (ServiceRoute serviceRoute : serviceRoutes) {
            RouterFunction<ServerResponse> current = route(serviceRoute.id())
                    .route(serviceRoute.predicate(), http())
                    .before(uri(serviceRoute.uri()))
                    .before(requestSize(maxRequestSize))
                    .before(this::propagateCorrelationId)
                    .after(addResponseHeader("X-Gateway-Route", serviceRoute.id()))
                    .build();
            routes = routes == null ? current : routes.and(current);
        }
        return routes;
    }

    /**
     * Reemplaza la cabecera entrante con el ID resuelto por el filtro compartido, para
     * que un valor inválido no llegue a generar un segundo ID en el servicio destino.
     */
    private ServerRequest propagateCorrelationId(ServerRequest request) {
        Object value = request.attribute(CorrelationIds.REQUEST_ATTRIBUTE).orElse(null);
        if (!(value instanceof String correlationId) || correlationId.isBlank()) {
            return request;
        }
        return ServerRequest.from(request)
                .headers(headers -> headers.set(CorrelationIds.HEADER, correlationId))
                .build();
    }

    private record ServiceRoute(String id, RequestPredicate predicate, String uri) {
    }
}
