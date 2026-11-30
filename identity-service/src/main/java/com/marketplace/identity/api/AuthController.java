package com.marketplace.identity.api;

import com.marketplace.identity.model.Buyer;
import com.marketplace.identity.repository.BuyerRepository;
import com.marketplace.identity.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final BuyerRepository buyers;
    private final JwtService jwt;
    private final BCryptPasswordEncoder encoder;

    public AuthController(BuyerRepository buyers, JwtService jwt, BCryptPasswordEncoder encoder) {
        this.buyers = buyers;
        this.jwt = jwt;
        this.encoder = encoder;
    }

    public record RegisterRequest(String email, String password) {
    }

    public record RegisterResponse(String email, String role) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record LoginResponse(String token, String tokenType) {
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        Buyer buyer = request.email() == null ? null
                : buyers.findByEmail(request.email()).orElse(null);
        if (buyer == null || request.password() == null
                || !encoder.matches(request.password(), buyer.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "credenciales inválidas");
        }
        return new LoginResponse(jwt.issue(buyer.getEmail(), buyer.getRole()), "Bearer");
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@RequestBody RegisterRequest request) {
        if (request.email() == null
                || !request.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "email inválido");
        }
        if (request.password() == null || request.password().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "la contraseña no puede estar vacía");
        }
        if (buyers.findByEmail(request.email()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "el email ya está registrado");
        }
        Buyer buyer = new Buyer(UUID.randomUUID().toString(), request.email(),
                encoder.encode(request.password()), "BUYER");
        buyers.save(buyer);
        return new RegisterResponse(buyer.getEmail(), buyer.getRole());
    }
}
