package com.marketplace.backoffice.seller;

import java.time.Instant;

public record SellerSnapshot(String id, String email, String legalName, String cuit,
                             String status, Instant createdAt) {
}
