package com.marketplace.seller.identity;

/** Asigna roles a usuarios mediante el endpoint interno de identity-service. */
public interface IdentityRoleClient {

    void assignRole(String email, String role);
}
