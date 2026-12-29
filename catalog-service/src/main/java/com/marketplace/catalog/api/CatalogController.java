package com.marketplace.catalog.api;

import com.marketplace.catalog.service.CatalogQuery;
import com.marketplace.catalog.service.CatalogService;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/catalog")
public class CatalogController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_QUERY_LENGTH = 100;
    private static final BigDecimal MAX_PRICE = new BigDecimal("999999999");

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
            @RequestParam(name = "sort", required = false) String sort,
            @RequestParam Map<String, String> params) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page debe ser >= 0 y size entre 1 y " + MAX_PAGE_SIZE);
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "minPrice no puede ser mayor que maxPrice");
        }
        validatePrice("minPrice", minPrice);
        validatePrice("maxPrice", maxPrice);
        if (q != null && q.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "q no puede superar los " + MAX_QUERY_LENGTH + " caracteres");
        }
        CatalogQuery.SortOption sortOption;
        try {
            sortOption = CatalogQuery.SortOption.from(sort);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
        Map<String, String> filters = new HashMap<>();
        params.forEach((key, value) -> {
            if (!key.equals("page") && !key.equals("size") && !key.equals("q")
                    && !key.equals("minPrice") && !key.equals("maxPrice") && !key.equals("sort")) {
                if (key.length() > MAX_QUERY_LENGTH
                        || (value != null && value.length() > MAX_QUERY_LENGTH)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "filtro inválido: " + key);
                }
                filters.put(key, value);
            }
        });
        String category = filters.remove("category");
        return catalog.list(new CatalogQuery(page, size, q, category,
                minPrice, maxPrice, filters, sortOption));
    }

    private void validatePrice(String field, BigDecimal value) {
        if (value != null && (value.signum() < 0 || value.compareTo(MAX_PRICE) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " debe estar entre 0 y " + MAX_PRICE.toPlainString());
        }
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

    public record DecreaseStockBatchRequest(String operationId,
                                            List<CatalogService.StockDecrementItem> items) {
    }

    @PostMapping("/offers/{offerId}/stock/decrease")
    public CatalogService.OfferSnapshot decreaseStock(
            @PathVariable(name = "offerId") String offerId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody DecreaseStockRequest request) {
        requireBody(request);
        return catalog.decreaseStock(offerId, request.quantity(), apiKey);
    }

    @PostMapping("/offers/stock/decrease")
    public List<CatalogService.OfferSnapshot> decreaseStockBatch(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody DecreaseStockBatchRequest request) {
        requireBody(request);
        return catalog.decreaseStockBatch(request.operationId(), request.items(), apiKey);
    }

    public record CreateOfferRequest(String productId, String sellerId,
                                     BigDecimal priceArs, int stock) {
    }

    @PostMapping("/offers")
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogService.OfferSnapshot createOffer(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody CreateOfferRequest request) {
        requireBody(request);
        return catalog.createOffer(apiKey, request.productId(), request.sellerId(),
                request.priceArs(), request.stock());
    }

    public record UpdateOfferRequest(String sellerId, BigDecimal priceArs, int stock) {
    }

    @PutMapping("/offers/{offerId}")
    public CatalogService.OfferSnapshot updateOffer(
            @PathVariable(name = "offerId") String offerId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody UpdateOfferRequest request) {
        requireBody(request);
        return catalog.updateOffer(apiKey, offerId, request.sellerId(),
                request.priceArs(), request.stock());
    }

    @GetMapping("/sellers/{sellerId}/offers")
    public List<CatalogService.OfferSnapshot> offersBySeller(
            @PathVariable(name = "sellerId") String sellerId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return catalog.offersBySeller(apiKey, sellerId);
    }

    private void requireBody(Object body) {
        if (body == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
    }
}
