package com.marketplace.identity.api;

import com.marketplace.identity.model.Buyer;
import com.marketplace.identity.repository.BuyerRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MeController {

    private final BuyerRepository buyers;

    public MeController(BuyerRepository buyers) {
        this.buyers = buyers;
    }

    public record MeResponse(String id, String email, String role) {
    }

    @GetMapping("/api/v1/me")
    public MeResponse me(Authentication authentication) {
        Buyer buyer = buyers.findById(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "credenciales inválidas"));
        return new MeResponse(buyer.getId(), buyer.getEmail(), buyer.getRole());
    }
}
