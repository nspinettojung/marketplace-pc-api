package com.marketplace.compatibility.api;

import com.marketplace.compatibility.service.CompatibilityService;
import com.marketplace.compatibility.service.RamItem;
import com.marketplace.compatibility.service.ValidationResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/compatibility")
public class CompatibilityController {

    private final CompatibilityService compatibility;

    public CompatibilityController(CompatibilityService compatibility) {
        this.compatibility = compatibility;
    }

    public record RamItemRequest(String productId, int quantity) {
    }

    public record ValidateRequest(String cpuId, String motherboardId,
                                  List<RamItemRequest> rams) {
    }

    @PostMapping("/validate")
    public ValidationResult validate(@RequestBody ValidateRequest request) {
        List<RamItem> rams = request.rams() == null ? List.of()
                : request.rams().stream()
                        .map(ram -> new RamItem(ram.productId(), ram.quantity()))
                        .toList();
        return compatibility.validate(request.cpuId(), request.motherboardId(), rams);
    }

    @GetMapping("/rules")
    public CompatibilityService.RulesView rules() {
        return compatibility.rules();
    }
}
