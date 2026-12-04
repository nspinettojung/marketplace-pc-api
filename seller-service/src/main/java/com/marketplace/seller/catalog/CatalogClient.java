package com.marketplace.seller.catalog;

import java.math.BigDecimal;
import java.util.List;

public interface CatalogClient {

    OfferSnapshot createOffer(String sellerId, String productId, BigDecimal priceArs, int stock);

    OfferSnapshot updateOffer(String sellerId, String offerId, BigDecimal priceArs, int stock);

    List<OfferSnapshot> offersBySeller(String sellerId);

    record OfferSnapshot(String offerId, String productId, String name, String sellerId,
                         BigDecimal priceArs, int stock, boolean available) {
    }
}
