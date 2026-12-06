package com.marketplace.seller.api;

import com.marketplace.seller.catalog.CatalogClient.OfferSnapshot;
import com.marketplace.seller.model.Seller;
import com.marketplace.seller.service.SellerService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/sellers")
public class SellerController {

    private final SellerService sellers;

    public SellerController(SellerService sellers) {
        this.sellers = sellers;
    }

    public record CreateSellerRequest(String legalName, String cuit) {
    }

    public record SellerResponse(String id, String email, String legalName, String cuit,
                                 String status, Instant createdAt) {
    }

    public record OfferRequest(String productId, BigDecimal priceArs, int stock) {
    }

    public record UpdateOfferRequest(BigDecimal priceArs, int stock) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SellerResponse create(Authentication authentication,
                                 @RequestBody CreateSellerRequest request) {
        return toResponse(sellers.create(authentication.getName(), request.legalName(),
                request.cuit()));
    }

    @GetMapping("/me")
    public SellerResponse me(Authentication authentication) {
        return toResponse(sellers.me(authentication.getName()));
    }

    @GetMapping("/internal")
    public List<SellerResponse> internalBatch(
            @RequestParam(name = "ids") String ids,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return sellers.internalBatch(ids, apiKey).stream().map(this::toResponse).toList();
    }

    @GetMapping("/internal/{id}")
    public SellerResponse internal(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return toResponse(sellers.internal(id, apiKey));
    }

    @PostMapping("/{id}/approve")
    public SellerResponse approve(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return toResponse(sellers.approve(apiKey, id));
    }

    @PostMapping("/me/offers")
    @ResponseStatus(HttpStatus.CREATED)
    public OfferSnapshot publishOffer(Authentication authentication,
                                      @RequestBody OfferRequest request) {
        return sellers.publishOffer(authentication.getName(), request.productId(),
                request.priceArs(), request.stock());
    }

    @PutMapping("/me/offers/{offerId}")
    public OfferSnapshot updateOffer(Authentication authentication,
                                     @PathVariable("offerId") String offerId,
                                     @RequestBody UpdateOfferRequest request) {
        return sellers.updateOffer(authentication.getName(), offerId, request.priceArs(),
                request.stock());
    }

    @GetMapping("/me/offers")
    public List<OfferSnapshot> offers(Authentication authentication) {
        return sellers.offers(authentication.getName());
    }

    private SellerResponse toResponse(Seller seller) {
        return new SellerResponse(seller.getId(), seller.getEmail(), seller.getLegalName(),
                seller.getCuit(), seller.getStatus().name(), seller.getCreatedAt());
    }
}
