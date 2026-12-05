package com.marketplace.builder.api;

import com.marketplace.builder.cart.CartSnapshot;
import com.marketplace.builder.service.BuildInput;
import com.marketplace.builder.service.BuildService;
import com.marketplace.builder.service.BuildView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/builds")
public class BuildController {

    private final BuildService builds;

    public BuildController(BuildService builds) {
        this.builds = builds;
    }

    public record RamItemRequest(String productId, int quantity) {
    }

    public record BuildRequest(String name, String cpuId, String motherboardId,
                               List<RamItemRequest> rams, String gpuId, String psuId) {
    }

    public record VisibilityRequest(String visibility) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BuildView create(Authentication authentication, @RequestBody BuildRequest request) {
        return builds.create(actor(authentication), input(request));
    }

    @GetMapping
    public List<BuildView> list(Authentication authentication) {
        return builds.list(actor(authentication));
    }

    @GetMapping("/{id}")
    public BuildView get(@PathVariable(name = "id") String id, Authentication authentication) {
        return builds.get(actor(authentication), id);
    }

    @PutMapping("/{id}")
    public BuildView update(@PathVariable(name = "id") String id,
                            Authentication authentication,
                            @RequestBody BuildRequest request) {
        return builds.update(actor(authentication), id, input(request));
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public BuildView duplicate(@PathVariable(name = "id") String id,
                               Authentication authentication) {
        return builds.duplicate(actor(authentication), id);
    }

    @PatchMapping("/{id}/visibility")
    public BuildView visibility(@PathVariable(name = "id") String id,
                                Authentication authentication,
                                @RequestBody VisibilityRequest request) {
        return builds.changeVisibility(actor(authentication), id, request.visibility());
    }

    @GetMapping("/shared/{shareToken}")
    public BuildView shared(@PathVariable(name = "shareToken") String shareToken) {
        return builds.shared(shareToken);
    }

    @PostMapping("/{id}/cart")
    public CartSnapshot toCart(@PathVariable(name = "id") String id,
                               @RequestParam(name = "strategy", defaultValue = "CHEAPEST")
                               String strategy,
                               @RequestHeader(name = "Authorization", required = false)
                               String authorization,
                               Authentication authentication) {
        return builds.toCart(actor(authentication), id, strategy, authorization);
    }

    private String actor(Authentication authentication) {
        return authentication == null ? null : authentication.getName();
    }

    private BuildInput input(BuildRequest request) {
        if (request == null) {
            return null;
        }
        List<BuildInput.RamInput> rams = request.rams() == null ? List.of()
                : request.rams().stream()
                        .map(ram -> ram == null ? null
                                : new BuildInput.RamInput(ram.productId(), ram.quantity()))
                        .toList();
        return new BuildInput(request.name(), request.cpuId(), request.motherboardId(),
                rams, request.gpuId(), request.psuId());
    }
}
