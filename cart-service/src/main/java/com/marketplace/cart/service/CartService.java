package com.marketplace.cart.service;

import com.marketplace.cart.catalog.CatalogClient;
import com.marketplace.cart.catalog.OfferSnapshot;
import com.marketplace.cart.model.Cart;
import com.marketplace.cart.model.CartItem;
import com.marketplace.cart.repository.CartRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class CartService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_QUANTITY = 999;
    private static final int MAX_LINES = 100;

    public record CartLine(String offerId, int quantity) {
    }

    private final CartRepository carts;
    private final CatalogClient catalog;

    public CartService(CartRepository carts, CatalogClient catalog) {
        this.carts = carts;
        this.catalog = catalog;
    }

    /**
     * Crea un carrito. Si el comprador está autenticado, devuelve el suyo
     * (creándolo si todavía no tiene) para mantener un carrito por comprador.
     */
    public synchronized Cart create(String ownerEmail) {
        if (ownerEmail == null) {
            return carts.save(new Cart(UUID.randomUUID().toString(), null));
        }
        return own(ownerEmail);
    }

    public synchronized Cart own(String ownerEmail) {
        return carts.findByOwnerEmail(ownerEmail)
                .orElseGet(() -> carts.save(new Cart(UUID.randomUUID().toString(), ownerEmail)));
    }

    public Cart get(String id) {
        requireId(id, "id");
        return carts.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Carrito no encontrado"));
    }

    /**
     * Un carrito de invitado se accede por id (capability). El carrito de un
     * comprador registrado solo lo puede ver y modificar su dueño.
     */
    public Cart getForActor(String id, String actorEmail) {
        Cart cart = get(id);
        String owner = cart.getOwnerEmail();
        if (owner == null) {
            return cart;
        }
        if (actorEmail == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "se requiere autenticación");
        }
        if (!owner.equals(actorEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "el carrito pertenece a otro comprador");
        }
        return cart;
    }

    public Cart addItem(String cartId, String offerId, int quantity, String actorEmail) {
        Cart cart = getForActor(cartId, actorEmail);
        requireId(offerId, "offerId");
        requireQuantity(quantity);
        OfferSnapshot offer = offerAvailable(offerId);
        int current = cart.findItem(offerId).map(CartItem::getQuantity).orElse(0);
        if (current + quantity > offer.stock()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "stock insuficiente");
        }
        cart.findItem(offerId).ifPresentOrElse(
                item -> item.addQuantity(quantity),
                () -> cart.addItem(new CartItem(offer.offerId(), offer.productId(), offer.name(),
                        offer.sellerId(), offer.priceArs(), quantity)));
        return carts.save(cart);
    }

    public Cart changeQuantity(String cartId, String offerId, int quantity, String actorEmail) {
        Cart cart = getForActor(cartId, actorEmail);
        requireId(offerId, "offerId");
        requireQuantity(quantity);
        CartItem item = cart.findItem(offerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado"));
        OfferSnapshot offer = offerAvailable(offerId);
        if (quantity > offer.stock()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "stock insuficiente");
        }
        item.changeQuantity(quantity);
        return carts.save(cart);
    }

    public void removeItem(String cartId, String offerId, String actorEmail) {
        Cart cart = getForActor(cartId, actorEmail);
        requireId(offerId, "offerId");
        CartItem item = cart.findItem(offerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado"));
        cart.removeItem(item);
        carts.save(cart);
    }

    /**
     * Vacía el carrito del comprador después de un checkout exitoso. Es
     * idempotente: si el comprador todavía no tiene carrito, no hace nada.
     */
    public void clearOwn(String ownerEmail) {
        if (ownerEmail == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "se requiere autenticación");
        }
        carts.findByOwnerEmail(ownerEmail).ifPresent(cart -> {
            cart.clearItems();
            carts.save(cart);
        });
    }

    /**
     * Suma los ítems del carrito de invitado al carrito del comprador y descarta
     * el de invitado. Revalida disponibilidad y stock antes de tocar el destino.
     */
    @Transactional
    public synchronized Cart merge(String guestCartId, String ownerEmail) {
        Cart guest = get(guestCartId);
        if (guest.getOwnerEmail() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "solo se puede fusionar un carrito de invitado");
        }
        Cart target = own(ownerEmail);
        for (CartItem guestItem : guest.getItems()) {
            OfferSnapshot offer = offerAvailable(guestItem.getOfferId());
            int current = target.findItem(guestItem.getOfferId())
                    .map(CartItem::getQuantity).orElse(0);
            if (current + guestItem.getQuantity() > offer.stock()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "stock insuficiente");
            }
            target.findItem(guestItem.getOfferId()).ifPresentOrElse(
                    item -> item.addQuantity(guestItem.getQuantity()),
                    () -> target.addItem(new CartItem(guestItem.getOfferId(), guestItem.getProductId(),
                            guestItem.getName(), guestItem.getSellerId(), guestItem.getUnitPriceArs(),
                            guestItem.getQuantity())));
        }
        Cart merged = carts.save(target);
        carts.delete(guest);
        return merged;
    }

    /**
     * Reemplaza el carrito del comprador con las líneas indicadas en una sola
     * operación: valida todas las ofertas antes de tocar el carrito, así una
     * oferta inválida no deja ítems a medio cargar. Es idempotente.
     */
    @Transactional
    public synchronized Cart replaceOwn(String ownerEmail, List<CartLine> lines) {
        if (ownerEmail == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "se requiere autenticación");
        }
        if (lines == null || lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el carrito no puede quedar vacío");
        }
        if (lines.size() > MAX_LINES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "el carrito no puede superar los " + MAX_LINES + " ítems");
        }
        Set<String> offerIds = new HashSet<>();
        List<CartItem> items = new ArrayList<>();
        for (CartLine line : lines) {
            if (line == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ítem de carrito inválido");
            }
            requireId(line.offerId(), "offerId");
            requireQuantity(line.quantity());
            if (!offerIds.add(line.offerId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "oferta repetida en el carrito");
            }
            OfferSnapshot offer = offerAvailable(line.offerId());
            if (line.quantity() > offer.stock()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "stock insuficiente");
            }
            items.add(new CartItem(offer.offerId(), offer.productId(), offer.name(),
                    offer.sellerId(), offer.priceArs(), line.quantity()));
        }
        Cart cart = own(ownerEmail);
        cart.clearItems();
        items.forEach(cart::addItem);
        return carts.save(cart);
    }

    public BigDecimal total(Cart cart) {
        return cart.getItems().stream()
                .map(item -> item.getUnitPriceArs().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private OfferSnapshot offerAvailable(String offerId) {
        OfferSnapshot offer = catalog.offer(offerId);
        if (offer == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Oferta no encontrada");
        }
        if (!offer.available()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la oferta no está disponible");
        }
        return offer;
    }

    private void requireId(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " inválido");
        }
    }

    private void requireQuantity(int quantity) {
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "la cantidad debe estar entre 1 y " + MAX_QUANTITY);
        }
    }
}
