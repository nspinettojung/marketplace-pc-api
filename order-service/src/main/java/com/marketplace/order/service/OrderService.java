package com.marketplace.order.service;

import com.marketplace.order.cart.CartClient;
import com.marketplace.order.cart.CartItemSnapshot;
import com.marketplace.order.cart.CartSnapshot;
import com.marketplace.order.catalog.CatalogClient;
import com.marketplace.order.catalog.OfferSnapshot;
import com.marketplace.order.inventory.InventoryClient;
import com.marketplace.order.inventory.ReservationConflictException;
import com.marketplace.order.inventory.ReservationItem;
import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderItem;
import com.marketplace.order.model.OrderStatus;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderService {

    private final OrderRepository orders;
    private final CartClient cart;
    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final String internalApiKey;

    public OrderService(OrderRepository orders, CartClient cart, CatalogClient catalog,
                        InventoryClient inventory,
                        @Value("${internal.api-key}") String internalApiKey) {
        this.orders = orders;
        this.cart = cart;
        this.catalog = catalog;
        this.inventory = inventory;
        this.internalApiKey = internalApiKey;
    }

    public Order checkout(String buyerEmail, String authorization) {
        CartSnapshot snapshot = cart.ownCart(authorization);
        if (snapshot == null || snapshot.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el carrito está vacío");
        }

        List<Map<String, Object>> issues = new ArrayList<>();
        Map<String, List<OrderItem>> bySeller = new LinkedHashMap<>();
        for (CartItemSnapshot item : snapshot.items()) {
            OfferSnapshot offer = catalog.offer(item.offerId());
            if (offer == null || !offer.available()) {
                issues.add(issue(item.offerId(), "UNAVAILABLE"));
                continue;
            }
            if (offer.priceArs().compareTo(item.unitPriceArs()) != 0) {
                Map<String, Object> issue = issue(item.offerId(), "PRICE_CHANGED");
                issue.put("cartPriceArs", item.unitPriceArs());
                issue.put("currentPriceArs", offer.priceArs());
                issues.add(issue);
                continue;
            }
            if (offer.stock() < item.quantity()) {
                Map<String, Object> issue = issue(item.offerId(), "INSUFFICIENT_STOCK");
                issue.put("requested", item.quantity());
                issue.put("available", offer.stock());
                issues.add(issue);
                continue;
            }
            bySeller.computeIfAbsent(offer.sellerId(), seller -> new ArrayList<>())
                    .add(new OrderItem(offer.offerId(), offer.productId(), offer.name(),
                            offer.priceArs(), item.quantity()));
        }

        if (!issues.isEmpty()) {
            throw new CheckoutConflictException(issues);
        }

        String orderId = UUID.randomUUID().toString();
        List<ReservationItem> reservationItems = snapshot.items().stream()
                .map(item -> new ReservationItem(item.offerId(), item.quantity()))
                .toList();
        try {
            inventory.reserve(orderId, reservationItems);
        } catch (ReservationConflictException exception) {
            throw new CheckoutConflictException(exception.getIssues());
        }

        Order order = new Order(orderId, buyerEmail, Instant.now(),
                OrderStatus.PENDING_PAYMENT);
        bySeller.forEach((sellerId, sellerItems) ->
                order.addSubOrder(new SubOrder(UUID.randomUUID().toString(), sellerId,
                        OrderStatus.PENDING_PAYMENT, sellerItems)));
        return orders.save(order);
    }

    public List<Order> history(String buyerEmail) {
        return orders.findByBuyerEmailOrderByCreatedAtDesc(buyerEmail);
    }

    public Order detail(String buyerEmail, String id) {
        Order order = orders.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada"));
        if (!order.getBuyerEmail().equals(buyerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "la orden pertenece a otro comprador");
        }
        return order;
    }

    /**
     * Callback interno desde payment-service cuando el pago fue aprobado.
     * Idempotente: si la orden ya está pagada responde igual sin volver a escribir.
     */
    public Order markPaid(String id, String apiKey) {
        requireInternalKey(apiKey);
        Order order = find(id);
        if (order.getStatus() == OrderStatus.PAID) {
            return order;
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la orden no está pendiente de pago");
        }
        order.markPaid();
        return orders.save(order);
    }

    /**
     * Callback interno desde payment-service cuando el pago fue rechazado o venció.
     */
    public Order cancel(String id, String apiKey) {
        requireInternalKey(apiKey);
        Order order = find(id);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return order;
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la orden ya no se puede cancelar");
        }
        order.cancel();
        return orders.save(order);
    }

    private Order find(String id) {
        return orders.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada"));
    }

    private void requireInternalKey(String apiKey) {
        if (apiKey == null || !apiKey.equals(internalApiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private Map<String, Object> issue(String offerId, String type) {
        Map<String, Object> issue = new LinkedHashMap<>();
        issue.put("offerId", offerId);
        issue.put("type", type);
        return issue;
    }
}
