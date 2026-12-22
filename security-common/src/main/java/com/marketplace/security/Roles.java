package com.marketplace.security;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Roles del marketplace y mapeo de claims JWT a autoridades de Spring Security.
 * Mantiene compatibilidad con tokens viejos que solo traen el claim {@code role}.
 */
public final class Roles {

    public static final String BUYER = "BUYER";
    public static final String SELLER = "SELLER";
    public static final String ADMIN = "ADMIN";
    public static final String SUPPORT = "SUPPORT";

    private static final Set<String> KNOWN = Set.of(BUYER, SELLER, ADMIN, SUPPORT);

    private Roles() {
    }

    public static boolean isValid(String role) {
        return normalize(role) != null;
    }

    public static String normalize(String role) {
        if (role == null) {
            return null;
        }
        String value = role.trim().toUpperCase(Locale.ROOT);
        return KNOWN.contains(value) ? value : null;
    }

    public static List<String> parse(String commaSeparated) {
        if (commaSeparated == null || commaSeparated.isBlank()) {
            return List.of();
        }
        Set<String> roles = new LinkedHashSet<>();
        Arrays.stream(commaSeparated.split(","))
                .map(Roles::normalize)
                .forEach(role -> {
                    if (role != null) {
                        roles.add(role);
                    }
                });
        return List.copyOf(roles);
    }

    /**
     * Devuelve autoridades {@code ROLE_*} a partir del claim {@code roles} y, si no
     * aporta ningún rol válido, del claim {@code role} de tokens anteriores.
     */
    public static List<String> authoritiesOf(Object rolesClaim, Object legacyRoleClaim) {
        Set<String> roles = new LinkedHashSet<>();
        collect(rolesClaim, roles);
        if (roles.isEmpty()) {
            collect(legacyRoleClaim, roles);
        }
        return roles.stream().map(role -> "ROLE_" + role).toList();
    }

    private static void collect(Object claim, Set<String> target) {
        if (claim instanceof Collection<?> values) {
            values.forEach(value -> add(value, target));
        } else {
            add(claim, target);
        }
    }

    private static void add(Object value, Set<String> target) {
        if (value instanceof String text) {
            String normalized = normalize(text);
            if (normalized != null) {
                target.add(normalized);
            }
        }
    }
}
