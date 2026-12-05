package com.marketplace.builder.service;

import com.marketplace.builder.cart.CartLine;
import com.marketplace.builder.catalog.CatalogComponent;
import com.marketplace.builder.catalog.CatalogComponent.OfferDetail;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Component
public class PricingService {

    public record Line(String productId, int quantity, String role, CatalogComponent component) {
    }

    public record Selection(List<BuildView.PricedComponent> offers, BigDecimal totalArs,
                            boolean complete, List<String> missingProductIds) {
    }

    public Selection cheapest(List<Line> lines) {
        List<BuildView.PricedComponent> offers = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Line line : lines) {
            Optional<OfferDetail> chosen = cheapestOffer(line.component(), line.quantity());
            if (chosen.isEmpty()) {
                missing.add(line.productId());
                continue;
            }
            BuildView.PricedComponent priced = priced(line, chosen.get());
            offers.add(priced);
            total = total.add(priced.subtotalArs());
        }
        return new Selection(offers, total, missing.isEmpty(), missing);
    }

    public List<CartLine> singleSellerLines(List<Line> lines) {
        List<List<OfferDetail>> eligible = new ArrayList<>();
        for (Line line : lines) {
            List<OfferDetail> offers = eligibleOffers(line.component(), line.quantity());
            if (offers.isEmpty()) {
                throw new ConversionConflictException(
                        "hay componentes sin oferta disponible: " + line.productId());
            }
            eligible.add(offers);
        }

        Set<String> common = new LinkedHashSet<>();
        eligible.getFirst().forEach(offer -> common.add(offer.sellerId()));
        for (List<OfferDetail> offers : eligible) {
            Set<String> sellers = new LinkedHashSet<>();
            offers.forEach(offer -> sellers.add(offer.sellerId()));
            common.retainAll(sellers);
        }
        if (common.isEmpty()) {
            throw new ConversionConflictException(
                    "no hay un vendedor con todos los componentes de la build");
        }

        String bestSeller = null;
        BigDecimal bestTotal = null;
        for (String seller : common) {
            BigDecimal total = BigDecimal.ZERO;
            boolean complete = true;
            for (int index = 0; index < lines.size(); index++) {
                Optional<OfferDetail> offer = eligible.get(index).stream()
                        .filter(candidate -> candidate.sellerId().equals(seller))
                        .min(offerComparator());
                if (offer.isEmpty()) {
                    complete = false;
                    break;
                }
                total = total.add(offer.get().priceArs()
                        .multiply(BigDecimal.valueOf(lines.get(index).quantity())));
            }
            if (complete && (bestTotal == null || total.compareTo(bestTotal) < 0
                    || (total.compareTo(bestTotal) == 0 && seller.compareTo(bestSeller) < 0))) {
                bestSeller = seller;
                bestTotal = total;
            }
        }
        if (bestSeller == null) {
            throw new ConversionConflictException(
                    "no hay un vendedor con todos los componentes de la build");
        }

        String seller = bestSeller;
        List<CartLine> result = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            Line line = lines.get(index);
            OfferDetail offer = eligible.get(index).stream()
                    .filter(candidate -> candidate.sellerId().equals(seller))
                    .min(offerComparator())
                    .orElseThrow();
            result.add(new CartLine(offer.id(), line.quantity()));
        }
        return result;
    }

    private BuildView.PricedComponent priced(Line line, OfferDetail offer) {
        BigDecimal subtotal = offer.priceArs().multiply(BigDecimal.valueOf(line.quantity()));
        return new BuildView.PricedComponent(line.productId(), line.component().name(),
                line.component().category(), line.role(), offer.id(), offer.sellerId(),
                offer.priceArs(), line.quantity(), subtotal);
    }

    private Optional<OfferDetail> cheapestOffer(CatalogComponent component, int quantity) {
        return eligibleOffers(component, quantity).stream().min(offerComparator());
    }

    private List<OfferDetail> eligibleOffers(CatalogComponent component, int quantity) {
        if (component.offers() == null) {
            return List.of();
        }
        return component.offers().stream()
                .filter(offer -> offer.priceArs() != null && offer.stock() >= quantity)
                .toList();
    }

    private Comparator<OfferDetail> offerComparator() {
        return Comparator.comparing(OfferDetail::priceArs).thenComparing(OfferDetail::id);
    }
}
