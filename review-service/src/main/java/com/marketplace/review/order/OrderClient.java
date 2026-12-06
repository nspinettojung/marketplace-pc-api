package com.marketplace.review.order;

public interface OrderClient {

    /**
     * Comprueba contra order-service si el comprador tiene una suborden
     * entregada que incluya el producto.
     */
    VerifiedPurchase verifiedPurchase(String buyerEmail, String productId);
}
