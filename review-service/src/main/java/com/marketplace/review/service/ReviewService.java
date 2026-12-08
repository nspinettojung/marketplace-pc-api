package com.marketplace.review.service;

import com.marketplace.review.model.Review;
import com.marketplace.review.order.OrderClient;
import com.marketplace.review.order.VerifiedPurchase;
import com.marketplace.review.repository.ReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ReviewService {

    private static final int MAX_ID_LENGTH = 128;

    public record ProductReviews(List<Review> items, long total, int page, int size,
                                 double averageRating) {
    }

    public record OwnReviews(List<Review> items, long total, int page, int size) {
    }

    private final ReviewRepository reviews;
    private final OrderClient orders;

    public ReviewService(ReviewRepository reviews, OrderClient orders) {
        this.reviews = reviews;
        this.orders = orders;
    }

    /**
     * Publica una reseña de producto. Solo se acepta si order-service confirma
     * una suborden entregada del comprador que contenga el producto.
     */
    public Review create(String buyerEmail, String productId, Integer rating, String comment) {
        String normalizedProduct = requireText(productId, "productId es obligatorio");
        if (rating == null || rating < 1 || rating > 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "rating debe estar entre 1 y 5");
        }
        String normalizedComment = normalizeComment(comment);
        if (reviews.findByBuyerEmailAndProductId(buyerEmail, normalizedProduct).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "ya existe una reseña de este producto");
        }

        VerifiedPurchase purchase = orders.verifiedPurchase(buyerEmail, normalizedProduct);
        if (purchase == null || !purchase.verified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "compra no verificada para este producto");
        }

        Review review = new Review(UUID.randomUUID().toString(), normalizedProduct, buyerEmail,
                purchase.orderId(), purchase.subOrderId(), rating, normalizedComment, Instant.now());
        return reviews.save(review);
    }

    public ProductReviews byProduct(String productId, int page, int size) {
        String normalizedProduct = requireText(productId, "productId es obligatorio");
        validatePagination(page, size);
        Page<Review> result = reviews.findByProductIdOrderByCreatedAtDesc(normalizedProduct,
                PageRequest.of(page, size));
        Double average = reviews.averageRating(normalizedProduct);
        double rounded = average == null ? 0.0 : Math.round(average * 10.0) / 10.0;
        return new ProductReviews(result.getContent(), result.getTotalElements(), page, size,
                rounded);
    }

    public OwnReviews mine(String buyerEmail, int page, int size) {
        validatePagination(page, size);
        Page<Review> result = reviews.findByBuyerEmailOrderByCreatedAtDesc(buyerEmail,
                PageRequest.of(page, size));
        return new OwnReviews(result.getContent(), result.getTotalElements(), page, size);
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page debe ser mayor o igual a 0");
        }
        if (size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "size debe estar entre 1 y 100");
        }
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_ID_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "productId no puede superar los " + MAX_ID_LENGTH + " caracteres");
        }
        return trimmed;
    }

    private String normalizeComment(String comment) {
        if (comment == null || comment.isBlank()) {
            return null;
        }
        String trimmed = comment.trim();
        if (trimmed.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "comment no puede superar los 1000 caracteres");
        }
        return trimmed;
    }
}
