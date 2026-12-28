package com.marketplace.seller.service;

import com.marketplace.seller.catalog.CatalogClient;
import com.marketplace.seller.catalog.CatalogClient.OfferSnapshot;
import com.marketplace.seller.catalog.CatalogException;
import com.marketplace.seller.identity.IdentityRoleClient;
import com.marketplace.seller.mp.MercadoPagoAuthClient;
import com.marketplace.seller.mp.MercadoPagoAuthClient.TokenResult;
import com.marketplace.seller.model.Seller;
import com.marketplace.seller.model.SellerConnection;
import com.marketplace.seller.model.SellerConnectionStatus;
import com.marketplace.seller.model.SellerStatus;
import com.marketplace.seller.repository.SellerConnectionRepository;
import com.marketplace.seller.repository.SellerRepository;
import com.marketplace.security.InternalApiKeys;
import com.marketplace.security.Roles;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class SellerService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_LEGAL_NAME = 200;
    private static final int MAX_BATCH_IDS = 100;
    private static final int MAX_STOCK = 1_000_000;
    private static final BigDecimal MAX_PRICE = new BigDecimal("999999999");

    private final SellerRepository sellers;
    private final SellerConnectionRepository connections;
    private final CatalogClient catalog;
    private final IdentityRoleClient identity;
    private final MercadoPagoAuthClient mercadoPagoAuth;
    private final CommissionService commissions;
    private final String internalApiKey;

    public SellerService(SellerRepository sellers, SellerConnectionRepository connections,
                         CatalogClient catalog, IdentityRoleClient identity,
                         MercadoPagoAuthClient mercadoPagoAuth, CommissionService commissions,
                         @Value("${internal.api-key}") String internalApiKey) {
        this.sellers = sellers;
        this.connections = connections;
        this.catalog = catalog;
        this.identity = identity;
        this.mercadoPagoAuth = mercadoPagoAuth;
        this.commissions = commissions;
        this.internalApiKey = internalApiKey;
    }

    @Transactional
    public Seller create(String email, String legalName, String cuit) {
        if (legalName == null || legalName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "la razón social es obligatoria");
        }
        String normalizedName = legalName.trim();
        if (normalizedName.length() > MAX_LEGAL_NAME) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "la razón social no puede superar los " + MAX_LEGAL_NAME + " caracteres");
        }
        if (cuit == null || !cuit.matches("^\\d{11}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "el CUIT debe tener 11 dígitos");
        }
        if (sellers.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "el email ya tiene un vendedor registrado");
        }
        if (sellers.existsByCuit(cuit)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "el CUIT ya está registrado");
        }
        return sellers.save(new Seller(UUID.randomUUID().toString(), email, normalizedName, cuit,
                Instant.now(), null));
    }

    public Seller me(String email) {
        return sellers.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "vendedor no encontrado"));
    }

    /**
     * Consulta interna para otros servicios (por ejemplo facturación) que
     * necesitan los datos fiscales del vendedor sin un token del vendedor.
     */
    public Seller internal(String sellerId, String apiKey) {
        requireKey(apiKey);
        return find(sellerId);
    }

    /**
     * Consulta interna en lote para reportes; devuelve solo los vendedores que
     * existen y omite los ids desconocidos.
     */
    public List<Seller> internalBatch(String ids, String apiKey) {
        requireKey(apiKey);
        List<String> parsed = Arrays.stream(ids == null ? new String[0] : ids.split(","))
                .map(String::trim)
                .filter(id -> !id.isEmpty())
                .distinct()
                .toList();
        if (parsed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids es obligatorio");
        }
        if (parsed.size() > MAX_BATCH_IDS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "ids no puede superar los " + MAX_BATCH_IDS + " elementos");
        }
        parsed.forEach(id -> requireId(id, "ids"));
        return sellers.findAllById(parsed);
    }

    /**
     * Aprueba al vendedor y le asigna el rol SELLER en identity-service.
     * Si identity falla, la transacción revierte la aprobación.
     */
    @Transactional
    public Seller approve(String sellerId) {
        Seller seller = find(sellerId);
        if (seller.getStatus() != SellerStatus.APPROVED) {
            seller.approve();
            sellers.save(seller);
            identity.assignRole(seller.getEmail(), Roles.SELLER);
        }
        return seller;
    }

    public OfferSnapshot publishOffer(String email, String productId, BigDecimal priceArs, int stock) {
        Seller seller = requireApproved(email);
        requireId(productId, "productId");
        validatePriceAndStock(priceArs, stock);
        try {
            return catalog.createOffer(seller.getId(), productId, priceArs, stock);
        } catch (CatalogException exception) {
            throw new ResponseStatusException(HttpStatus.valueOf(exception.getStatus()),
                    exception.getMessage());
        }
    }

    public OfferSnapshot updateOffer(String email, String offerId, BigDecimal priceArs, int stock) {
        Seller seller = requireApproved(email);
        requireId(offerId, "offerId");
        validatePriceAndStock(priceArs, stock);
        try {
            return catalog.updateOffer(seller.getId(), offerId, priceArs, stock);
        } catch (CatalogException exception) {
            throw new ResponseStatusException(HttpStatus.valueOf(exception.getStatus()),
                    exception.getMessage());
        }
    }

    public List<OfferSnapshot> offers(String email) {
        Seller seller = me(email);
        try {
            return catalog.offersBySeller(seller.getId());
        } catch (CatalogException exception) {
            throw new ResponseStatusException(HttpStatus.valueOf(exception.getStatus()),
                    exception.getMessage());
        }
    }

    @Transactional
    public String authorizeMercadoPago(String email) {
        Seller seller = me(email);
        String state = CommissionService.newState();
        connections.save(new SellerConnection(seller.getId(), state, Instant.now()));
        return mercadoPagoAuth.authorizeUrl(state);
    }

    @Transactional
    public String callbackMercadoPago(String state, String code) {
        if (state == null || state.isBlank() || code == null || code.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "state y code son obligatorios");
        }
        SellerConnection connection = connections.findByState(state)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "state inválido o expirado"));
        if (connection.getStatus() == SellerConnectionStatus.LINKED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "esta vinculación ya fue completada");
        }
        TokenResult token;
        try {
            token = mercadoPagoAuth.exchangeCode(code.trim());
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "no se pudo vincular la cuenta de Mercado Pago");
        }
        if (token == null || token.userId() == null || token.userId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Mercado Pago no devolvió el identificador de cuenta");
        }
        String mpUserId = token.userId();
        requireId(mpUserId, "mpUserId");
        connection.link(mpUserId, Instant.now());
        connections.save(connection);
        Seller seller = sellers.findById(connection.getSellerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "vendedor no encontrado"));
        seller.linkMercadoPago(mpUserId);
        sellers.save(seller);
        return mpUserId;
    }

    @Transactional
    public BigDecimal setCommissionRate(String email, BigDecimal rate) {
        try {
            return commissions.setSellerRate(email, rate);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public SellerCommissionView commissionFor(String sellerId, String category, String apiKey) {
        requireKey(apiKey);
        Seller seller = find(sellerId);
        CommissionService.CommissionRate rate = commissions.resolve(seller, category);
        return new SellerCommissionView(seller.getId(), rate.rate(), rate.source(),
                seller.getMpUserId(), connectionStatus(seller));
    }

    private String connectionStatus(Seller seller) {
        return connections.findById(seller.getId())
                .map(connection -> connection.getStatus().name())
                .orElse(seller.getMpUserId() != null
                        ? SellerConnectionStatus.LINKED.name() : "UNLINKED");
    }

    public record SellerCommissionView(String sellerId, BigDecimal commissionRate, String source,
                                       String mpUserId, String connectionStatus) {
    }

    private Seller requireApproved(String email) {
        Seller seller = me(email);
        if (seller.getStatus() != SellerStatus.APPROVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "el vendedor todavía no está aprobado");
        }
        return seller;
    }

    private void validatePriceAndStock(BigDecimal priceArs, int stock) {
        if (priceArs == null || priceArs.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "priceArs debe ser > 0");
        }
        if (priceArs.compareTo(MAX_PRICE) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "priceArs no puede superar " + MAX_PRICE.toPlainString());
        }
        if (stock < 0 || stock > MAX_STOCK) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "stock debe estar entre 0 y " + MAX_STOCK);
        }
    }

    private Seller find(String sellerId) {
        requireId(sellerId, "sellerId");
        return sellers.findById(sellerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "vendedor no encontrado"));
    }

    private void requireId(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " inválido");
        }
    }

    private void requireKey(String apiKey) {
        if (!keyMatches(apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private boolean keyMatches(String apiKey) {
        return InternalApiKeys.matches(apiKey, internalApiKey);
    }
}
