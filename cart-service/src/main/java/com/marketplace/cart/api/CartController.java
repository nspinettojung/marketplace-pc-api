package com.marketplace.cart.api;

import com.marketplace.cart.model.Cart;
import com.marketplace.cart.service.CartService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class CartController {

    private final CartService carts;

    public CartController(CartService carts) {
        this.carts = carts;
    }

    public record ItemResponse(String offerId, String productId, String name, String sellerId,
                               BigDecimal unitPriceArs, int quantity, BigDecimal subtotal) {
    }

    public record CartResponse(String id, List<ItemResponse> items, BigDecimal total) {
    }

    public record AddItemRequest(String offerId, int quantity) {
    }

    public record UpdateQuantityRequest(int quantity) {
    }

    public record ReplaceCartRequest(List<AddItemRequest> items) {
    }

    @PostMapping("/carts")
    @ResponseStatus(HttpStatus.CREATED)
    public CartResponse create(Authentication authentication) {
        return toResponse(carts.create(actor(authentication)));
    }

    @GetMapping("/cart")
    public CartResponse own(Authentication authentication) {
        return toResponse(carts.own(actor(authentication)));
    }

    @PutMapping("/carts")
    public CartResponse replace(Authentication authentication,
                                @RequestBody ReplaceCartRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        List<CartService.CartLine> lines = request.items() == null
                ? List.of()
                : request.items().stream()
                        .map(item -> new CartService.CartLine(item.offerId(), item.quantity()))
                        .toList();
        return toResponse(carts.replaceOwn(actor(authentication), lines));
    }

    @GetMapping("/carts/{id}")
    public CartResponse get(@PathVariable(name = "id") String id, Authentication authentication) {
        return toResponse(carts.getForActor(id, actor(authentication)));
    }

    @PostMapping("/carts/{id}/items")
    public CartResponse addItem(@PathVariable(name = "id") String id,
                                @RequestBody AddItemRequest request,
                                Authentication authentication) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        return toResponse(carts.addItem(id, request.offerId(), request.quantity(), actor(authentication)));
    }

    @PatchMapping("/carts/{id}/items/{offerId}")
    public CartResponse updateItem(@PathVariable(name = "id") String id,
                                   @PathVariable(name = "offerId") String offerId,
                                   @RequestBody UpdateQuantityRequest request,
                                   Authentication authentication) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        return toResponse(carts.changeQuantity(id, offerId, request.quantity(), actor(authentication)));
    }

    @DeleteMapping("/cart/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearOwn(Authentication authentication) {
        carts.clearOwn(actor(authentication));
    }

    @DeleteMapping("/carts/{id}/items/{offerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@PathVariable(name = "id") String id,
                           @PathVariable(name = "offerId") String offerId,
                           Authentication authentication) {
        carts.removeItem(id, offerId, actor(authentication));
    }

    @PostMapping("/carts/{id}/merge")
    public CartResponse merge(@PathVariable(name = "id") String id, Authentication authentication) {
        return toResponse(carts.merge(id, actor(authentication)));
    }

    private String actor(Authentication authentication) {
        return authentication == null ? null : authentication.getName();
    }

    CartResponse toResponse(Cart cart) {
        List<ItemResponse> items = cart.getItems().stream()
                .map(item -> new ItemResponse(item.getOfferId(), item.getProductId(), item.getName(),
                        item.getSellerId(), item.getUnitPriceArs(), item.getQuantity(), item.getSubtotal()))
                .toList();
        return new CartResponse(cart.getId(), items, carts.total(cart));
    }
}
