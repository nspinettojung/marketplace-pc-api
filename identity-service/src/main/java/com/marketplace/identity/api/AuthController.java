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

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final int MAX_EMAIL_LENGTH = 254;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_BYTES = 72;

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
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        Buyer buyer = request.email() == null ? null
                : buyers.findByEmail(request.email()).orElse(null);
        if (buyer == null || !validPasswordShape(request.password())
                || !encoder.matches(request.password(), buyer.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "credenciales inválidas");
        }
        return new LoginResponse(jwt.issue(buyer.getEmail(), buyer.getRole(), buyer.getRoles()), "Bearer");
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@RequestBody RegisterRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        String email = request.email() == null ? null : request.email().trim();
        if (email == null || email.isEmpty() || email.length() > MAX_EMAIL_LENGTH
                || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "email inválido");
        }
        String password = request.password();
        if (password == null || password.isBlank()
                || password.getBytes(StandardCharsets.UTF_8).length < MIN_PASSWORD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "la contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "la contraseña no puede superar los " + MAX_PASSWORD_BYTES + " bytes");
        }
        if (buyers.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "el email ya está registrado");
        }
        Buyer buyer = new Buyer(UUID.randomUUID().toString(), email,
                encoder.encode(password), "BUYER");
        buyers.save(buyer);
        return new RegisterResponse(buyer.getEmail(), buyer.getRole());
    }

    private boolean validPasswordShape(String password) {
        if (password == null || password.isBlank()) {
            return false;
        }
        int bytes = password.getBytes(StandardCharsets.UTF_8).length;
        return bytes >= MIN_PASSWORD_LENGTH && bytes <= MAX_PASSWORD_BYTES;
    }
}
