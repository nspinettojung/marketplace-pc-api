package com.marketplace.identity.api;

import com.marketplace.identity.model.Buyer;
import com.marketplace.identity.repository.BuyerRepository;
import com.marketplace.security.Roles;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Asignación interna de roles: la invocan otros servicios con X-Internal-Api-Key. */
@RestController
@RequestMapping("/internal/users")
public class InternalRoleController {

    private final BuyerRepository buyers;

    public InternalRoleController(BuyerRepository buyers) {
        this.buyers = buyers;
    }

    public record RoleAssignmentRequest(String role) {
    }

    public record RoleAssignmentResponse(String email, String role, List<String> roles) {
    }

    @PostMapping("/{email}/role")
    @Transactional
    public RoleAssignmentResponse assignRole(@PathVariable("email") String email,
                                             @RequestBody RoleAssignmentRequest request) {
        if (request == null || !Roles.isValid(request.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "rol inválido");
        }
        Buyer buyer = buyers.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "usuario no encontrado"));
        buyer.assignRole(Roles.normalize(request.role()));
        buyers.save(buyer);
        return new RoleAssignmentResponse(buyer.getEmail(), buyer.getRole(), buyer.getRoles());
    }
}
