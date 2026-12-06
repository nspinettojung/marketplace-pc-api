package com.marketplace.review.api;

import com.marketplace.review.model.Review;
import com.marketplace.review.service.ReviewService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reviews")
public class ReviewController {

    private final ReviewService reviews;

    public ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    public record CreateReviewRequest(String productId, Integer rating, String comment) {
    }

    public record ReviewResponse(String id, String productId, int rating, String comment,
                                 Instant createdAt) {
    }

    public record ProductReviewsResponse(List<ReviewResponse> items, long total, int page, int size,
                                         double averageRating) {
    }

    public record ReviewPageResponse(List<ReviewResponse> items, long total, int page, int size) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse create(Authentication authentication,
                                 @RequestBody CreateReviewRequest request) {
        Review review = reviews.create(authentication.getName(), request.productId(),
                request.rating(), request.comment());
        return toResponse(review);
    }

    @GetMapping("/products/{productId}")
    public ProductReviewsResponse byProduct(
            @PathVariable("productId") String productId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        ReviewService.ProductReviews result = reviews.byProduct(productId, page, size);
        return new ProductReviewsResponse(result.items().stream().map(this::toResponse).toList(),
                result.total(), result.page(), result.size(), result.averageRating());
    }

    @GetMapping("/me")
    public ReviewPageResponse mine(
            Authentication authentication,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        ReviewService.OwnReviews result = reviews.mine(authentication.getName(), page, size);
        return new ReviewPageResponse(result.items().stream().map(this::toResponse).toList(),
                result.total(), result.page(), result.size());
    }

    private ReviewResponse toResponse(Review review) {
        return new ReviewResponse(review.getId(), review.getProductId(), review.getRating(),
                review.getComment(), review.getCreatedAt());
    }
}
