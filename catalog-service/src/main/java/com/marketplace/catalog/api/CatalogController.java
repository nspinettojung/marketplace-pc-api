package com.marketplace.catalog.api;

import com.marketplace.catalog.service.CatalogService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/catalog")
public class CatalogController {

    private static final int MAX_PAGE_SIZE = 100;

    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/components")
    public CatalogService.CatalogPage list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "minPrice", required = false) BigDecimal minPrice,
            @RequestParam(name = "maxPrice", required = false) BigDecimal maxPrice,
            @RequestParam Map<String, String> params) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page debe ser >= 0 y size entre 1 y " + MAX_PAGE_SIZE);
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "minPrice no puede ser mayor que maxPrice");
        }
        Map<String, String> filters = new HashMap<>();
        params.forEach((key, value) -> {
            if (!key.equals("page") && !key.equals("size") && !key.equals("q")
                    && !key.equals("minPrice") && !key.equals("maxPrice")) {
                filters.put(key, value);
            }
        });
        return catalog.list(page, size, filters, q, minPrice, maxPrice);
    }

    @GetMapping("/components/{id}")
    public CatalogService.ComponentDetail detail(@PathVariable(name = "id") String id) {
        return catalog.detail(id);
    }

    @GetMapping("/offers/{offerId}")
    public CatalogService.OfferSnapshot offer(@PathVariable(name = "offerId") String offerId) {
        return catalog.offer(offerId);
    }

    public record DecreaseStockRequest(int quantity) {
    }

    @PostMapping("/offers/{offerId}/stock/decrease")
    public CatalogService.OfferSnapshot decreaseStock(
            @PathVariable(name = "offerId") String offerId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody DecreaseStockRequest request) {
        return catalog.decreaseStock(offerId, request.quantity(), apiKey);
    }
}
