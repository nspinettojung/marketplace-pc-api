package com.marketplace.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RolesTest {

    @Test
    void normalizesOnlyKnownRoles() {
        assertEquals("ADMIN", Roles.normalize(" admin "));
        assertEquals("SUPPORT", Roles.normalize("support"));
        assertNull(Roles.normalize("ROOT"));
        assertNull(Roles.normalize(null));
        assertTrue(Roles.isValid("seller"));
        assertFalse(Roles.isValid("INVENTADO"));
    }

    @Test
    void mapsRolesClaimToAuthorities() {
        assertEquals(List.of("ROLE_BUYER", "ROLE_SELLER", "ROLE_ADMIN"),
                Roles.authoritiesOf(List.of("BUYER", "SELLER", "admin", "OTRO"), "BUYER"));
    }

    @Test
    void fallsBackToLegacyRoleClaim() {
        assertEquals(List.of("ROLE_BUYER"), Roles.authoritiesOf(null, "BUYER"));
        assertEquals(List.of("ROLE_SELLER"), Roles.authoritiesOf(List.of("DESCONOCIDO"), "SELLER"));
    }

    @Test
    void returnsNoAuthoritiesWhenNoKnownRoleExists() {
        assertEquals(List.of(), Roles.authoritiesOf(null, null));
        assertEquals(List.of(), Roles.authoritiesOf(List.of("X", 42), "ROOT"));
    }

    @Test
    void parsesCommaSeparatedRolesIgnoringDuplicatesAndInvalidValues() {
        assertEquals(List.of("BUYER", "SELLER"), Roles.parse("BUYER, seller, SELLER, OTRO"));
        assertEquals(List.of(), Roles.parse(""));
        assertEquals(List.of(), Roles.parse(null));
    }
}
