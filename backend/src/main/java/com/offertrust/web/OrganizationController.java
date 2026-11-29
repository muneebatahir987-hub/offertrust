package com.offertrust.web;

import com.offertrust.domain.Role;
import com.offertrust.service.CurrentUserService;
import com.offertrust.service.OrganizationService;
import com.offertrust.web.dto.Dtos.CreateOrganizationRequest;
import com.offertrust.web.dto.Dtos.OrganizationView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/organizations")
@RequiredArgsConstructor
public class OrganizationController {
    private final OrganizationService orgs;
    private final CurrentUserService current;

    @GetMapping
    public List<OrganizationView> list() {
        return orgs.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrganizationView create(Authentication a, @Valid @RequestBody CreateOrganizationRequest r) {
        current.requireRole(a, Role.COORDINATOR);
        return orgs.create(r, true);
    }

    /** Body: {@code {"verified": true|false}} (defaults to true). */
    @PatchMapping("/{id}/verify")
    public OrganizationView verify(Authentication a, @PathVariable UUID id, @RequestBody(required = false) Map<String, Boolean> body) {
        current.requireRole(a, Role.COORDINATOR);
        boolean verified = body == null || body.getOrDefault("verified", true);
        return orgs.setVerified(id, verified);
    }
}
