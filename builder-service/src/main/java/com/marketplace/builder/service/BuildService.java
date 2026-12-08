package com.marketplace.builder.service;

import com.marketplace.builder.cart.CartClient;
import com.marketplace.builder.cart.CartLine;
import com.marketplace.builder.cart.CartSnapshot;
import com.marketplace.builder.catalog.CatalogClient;
import com.marketplace.builder.catalog.CatalogComponent;
import com.marketplace.builder.compatibility.CompatibilityClient;
import com.marketplace.builder.compatibility.Issue;
import com.marketplace.builder.compatibility.RamSelection;
import com.marketplace.builder.compatibility.ValidationResult;
import com.marketplace.builder.model.Build;
import com.marketplace.builder.model.BuildRam;
import com.marketplace.builder.model.Visibility;
import com.marketplace.builder.repository.BuildRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class BuildService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_RAM_ITEMS = 20;
    private static final int MAX_QUANTITY = 999;

    private record Resolved(CatalogComponent cpu, CatalogComponent motherboard,
                            CatalogComponent gpu, CatalogComponent psu,
                            List<PowerCalculator.Ram> rams, List<PricingService.Line> lines) {
    }

    private record Assembled(BuildView view, Resolved resolved) {
    }

    private final BuildRepository builds;
    private final CatalogClient catalog;
    private final CompatibilityClient compatibility;
    private final CartClient cart;
    private final PowerCalculator power;
    private final PricingService pricing;

    public BuildService(BuildRepository builds, CatalogClient catalog,
                        CompatibilityClient compatibility, CartClient cart,
                        PowerCalculator power, PricingService pricing) {
        this.builds = builds;
        this.catalog = catalog;
        this.compatibility = compatibility;
        this.cart = cart;
        this.power = power;
        this.pricing = pricing;
    }

    @Transactional
    public BuildView create(String ownerEmail, BuildInput input) {
        validateInput(input);
        Build build = Build.empty();
        build.setId("build-" + UUID.randomUUID());
        build.setOwnerEmail(ownerEmail);
        build.setVisibility(Visibility.PRIVATE);
        Instant now = Instant.now();
        build.setCreatedAt(now);
        build.setUpdatedAt(now);
        apply(build, input);
        builds.save(build);
        return assemble(build).view();
    }

    public List<BuildView> list(String ownerEmail) {
        return builds.findByOwnerEmailOrderByCreatedAtDesc(ownerEmail).stream()
                .map(build -> assemble(build).view())
                .toList();
    }

    public BuildView get(String ownerEmail, String buildId) {
        return assemble(findOwn(ownerEmail, buildId)).view();
    }

    @Transactional
    public BuildView update(String ownerEmail, String buildId, BuildInput input) {
        validateInput(input);
        Build build = findOwn(ownerEmail, buildId);
        apply(build, input);
        build.setUpdatedAt(Instant.now());
        builds.save(build);
        return assemble(build).view();
    }

    @Transactional
    public BuildView duplicate(String ownerEmail, String buildId) {
        Build source = findOwn(ownerEmail, buildId);
        Build copy = Build.empty();
        copy.setId("build-" + UUID.randomUUID());
        copy.setOwnerEmail(ownerEmail);
        copy.setName(source.getName() + " (copia)");
        copy.setCpuId(source.getCpuId());
        copy.setMotherboardId(source.getMotherboardId());
        copy.setGpuId(source.getGpuId());
        copy.setPsuId(source.getPsuId());
        copy.setRams(source.getRams());
        copy.setVisibility(Visibility.PRIVATE);
        Instant now = Instant.now();
        copy.setCreatedAt(now);
        copy.setUpdatedAt(now);
        builds.save(copy);
        return assemble(copy).view();
    }

    @Transactional
    public BuildView changeVisibility(String ownerEmail, String buildId, String visibility) {
        Build build = findOwn(ownerEmail, buildId);
        Visibility parsed = visibility(visibility);
        if (parsed == Visibility.PUBLIC && build.getShareToken() == null) {
            build.setShareToken("share-" + UUID.randomUUID());
        }
        build.setVisibility(parsed);
        build.setUpdatedAt(Instant.now());
        builds.save(build);
        return assemble(build).view();
    }

    public BuildView shared(String shareToken) {
        requireText(shareToken, "shareToken");
        Build build = builds.findByShareToken(shareToken)
                .filter(candidate -> candidate.getVisibility() == Visibility.PUBLIC)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Build compartida no encontrada"));
        return assemble(build).view();
    }

    public CartSnapshot toCart(String ownerEmail, String buildId, String strategy,
                               String authorization) {
        Build build = findOwn(ownerEmail, buildId);
        Assembled assembled = assemble(build);
        if (!assembled.view().validation().valid()) {
            throw new ConversionConflictException("la build tiene errores de compatibilidad");
        }
        if (!assembled.view().pricing().complete()) {
            throw new ConversionConflictException("hay componentes sin oferta disponible: "
                    + String.join(", ", assembled.view().pricing().missingProductIds()));
        }
        if (authorization == null || authorization.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "se requiere autenticación");
        }
        String normalized = strategy == null ? "CHEAPEST" : strategy.trim().toUpperCase(Locale.ROOT);
        List<CartLine> lines = switch (normalized) {
            case "CHEAPEST" -> assembled.view().pricing().offers().stream()
                    .map(offer -> new CartLine(offer.offerId(), offer.quantity()))
                    .toList();
            case "SINGLE_SELLER" -> pricing.singleSellerLines(assembled.resolved().lines());
            default -> throw new InvalidBuildException(
                    "strategy debe ser CHEAPEST o SINGLE_SELLER");
        };
        return cart.replaceCart(authorization, lines);
    }

    private Assembled assemble(Build build) {
        Resolved resolved = resolve(build);

        List<RamSelection> ramSelections = build.getRams().stream()
                .map(ram -> new RamSelection(ram.productId(), ram.quantity()))
                .toList();
        ValidationResult validation = compatibility.validate(build.getCpuId(),
                build.getMotherboardId(), ramSelections);

        List<Issue> issues = new ArrayList<>(validation.issues() == null
                ? List.of() : validation.issues());
        int estimated = power.estimatedW(resolved.cpu(), resolved.rams(), resolved.gpu());
        int recommended = power.recommendedPsuW(estimated);
        if (resolved.psu() != null) {
            long wattage = power.number(resolved.psu(), "wattage");
            if (wattage < recommended) {
                issues.add(new Issue("WARNING", "PSU_INSUFFICIENT_WATTAGE",
                        List.of(resolved.psu().id()),
                        "La fuente de " + wattage + " W no alcanza los " + recommended
                                + " W recomendados."));
            }
        }
        issues.sort(Comparator.comparingInt(issue -> severityRank(issue.severity())));

        PricingService.Selection selection = pricing.cheapest(resolved.lines());
        BuildView view = new BuildView(
                build.getId(), build.getName(), build.getVisibility().name(), build.getShareToken(),
                new BuildView.Components(build.getCpuId(), build.getMotherboardId(),
                        build.getGpuId(), build.getPsuId(),
                        build.getRams().stream()
                                .map(ram -> new BuildView.Ram(ram.productId(), ram.quantity()))
                                .toList()),
                new BuildView.Validation(validation.rulesVersion(), validation.valid(), issues),
                estimated, recommended,
                new BuildView.Pricing(selection.offers(), selection.totalArs(),
                        selection.complete(), selection.missingProductIds()),
                build.getCreatedAt(), build.getUpdatedAt());
        return new Assembled(view, resolved);
    }

    private Resolved resolve(Build build) {
        CatalogComponent cpu = fetch(build.getCpuId(), "CPU", "cpuId");
        CatalogComponent motherboard = fetch(build.getMotherboardId(), "MOTHERBOARD",
                "motherboardId");

        List<PowerCalculator.Ram> rams = new ArrayList<>();
        List<PricingService.Line> lines = new ArrayList<>();
        lines.add(new PricingService.Line(cpu.id(), 1, "CPU", cpu));
        lines.add(new PricingService.Line(motherboard.id(), 1, "MOTHERBOARD", motherboard));
        for (BuildRam ram : build.getRams()) {
            CatalogComponent component = fetch(ram.productId(), "RAM", "rams");
            power.number(component, "modules");
            rams.add(new PowerCalculator.Ram(component, ram.quantity()));
            lines.add(new PricingService.Line(component.id(), ram.quantity(), "RAM", component));
        }

        CatalogComponent gpu = null;
        if (build.getGpuId() != null) {
            gpu = fetch(build.getGpuId(), "GPU", "gpuId");
            power.number(gpu, "tdp_w");
            lines.add(new PricingService.Line(gpu.id(), 1, "GPU", gpu));
        }

        CatalogComponent psu = null;
        if (build.getPsuId() != null) {
            psu = fetch(build.getPsuId(), "PSU", "psuId");
            power.number(psu, "wattage");
            lines.add(new PricingService.Line(psu.id(), 1, "PSU", psu));
        }

        power.number(cpu, "tdp_w");
        return new Resolved(cpu, motherboard, gpu, psu, rams, lines);
    }

    private CatalogComponent fetch(String componentId, String category, String field) {
        CatalogComponent component = catalog.findComponent(componentId);
        if (component.category() == null || !category.equalsIgnoreCase(component.category())) {
            throw new InvalidBuildException(field + " debe ser de categoría " + category);
        }
        return component;
    }

    private Build findOwn(String ownerEmail, String buildId) {
        requireId(buildId, "id");
        Build build = builds.findById(buildId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Build no encontrada"));
        if (!build.getOwnerEmail().equals(ownerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "la build pertenece a otro comprador");
        }
        return build;
    }

    private void apply(Build build, BuildInput input) {
        build.setName(input.name().trim());
        build.setCpuId(input.cpuId());
        build.setMotherboardId(input.motherboardId());
        build.setGpuId(blankToNull(input.gpuId()));
        build.setPsuId(blankToNull(input.psuId()));
        build.setRams(input.rams() == null ? List.of() : input.rams().stream()
                .map(ram -> new BuildRam(ram.productId(), ram.quantity()))
                .toList());
    }

    private void validateInput(BuildInput input) {
        if (input == null) {
            throw new InvalidBuildException("la build es obligatoria");
        }
        if (isBlank(input.name())) {
            throw new InvalidBuildException("name es obligatorio");
        }
        String name = input.name().trim();
        if (name.length() > MAX_NAME_LENGTH) {
            throw new InvalidBuildException(
                    "name no puede superar los " + MAX_NAME_LENGTH + " caracteres");
        }
        if (isBlank(input.cpuId()) || isBlank(input.motherboardId())) {
            throw new InvalidBuildException("cpuId y motherboardId son obligatorios");
        }
        requireId(input.cpuId(), "cpuId");
        requireId(input.motherboardId(), "motherboardId");
        if (!isBlank(input.gpuId())) {
            requireId(input.gpuId(), "gpuId");
        }
        if (!isBlank(input.psuId())) {
            requireId(input.psuId(), "psuId");
        }
        List<BuildInput.RamInput> rams = input.rams() == null ? List.of() : input.rams();
        if (rams.size() > MAX_RAM_ITEMS) {
            throw new InvalidBuildException(
                    "no se pueden agregar más de " + MAX_RAM_ITEMS + " módulos de RAM");
        }
        Set<String> seen = new HashSet<>();
        for (BuildInput.RamInput ram : rams) {
            if (ram == null || isBlank(ram.productId())) {
                throw new InvalidBuildException("cada RAM debe tener productId");
            }
            requireId(ram.productId(), "rams.productId");
            if (ram.quantity() < 1 || ram.quantity() > MAX_QUANTITY) {
                throw new InvalidBuildException(
                        "la cantidad de RAM debe estar entre 1 y " + MAX_QUANTITY);
            }
            if (!seen.add(ram.productId())) {
                throw new InvalidBuildException("RAM duplicada: " + ram.productId());
            }
        }
    }

    private void requireId(String value, String field) {
        requireText(value, field);
        if (value.trim().length() > MAX_ID_LENGTH || !ID_PATTERN.matcher(value.trim()).matches()) {
            throw new InvalidBuildException(field + " inválido");
        }
    }

    private void requireText(String value, String field) {
        if (isBlank(value)) {
            throw new InvalidBuildException(field + " es obligatorio");
        }
        if (value.length() > MAX_ID_LENGTH) {
            throw new InvalidBuildException(field + " inválido");
        }
    }

    private Visibility visibility(String value) {
        if (isBlank(value)) {
            throw new InvalidBuildException("visibility debe ser PRIVATE o PUBLIC");
        }
        try {
            return Visibility.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new InvalidBuildException("visibility debe ser PRIVATE o PUBLIC");
        }
    }

    private int severityRank(String severity) {
        return switch (severity) {
            case "ERROR" -> 0;
            case "WARNING" -> 1;
            default -> 2;
        };
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value;
    }
}
