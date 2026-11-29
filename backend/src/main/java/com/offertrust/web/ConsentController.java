package com.offertrust.web;

import com.offertrust.domain.ConsentStatus;
import com.offertrust.domain.Role;
import com.offertrust.service.ConsentService;
import com.offertrust.service.CurrentUserService;
import com.offertrust.web.dto.Dtos.CandidateCheck;
import com.offertrust.web.dto.Dtos.ConsentView;
import com.offertrust.web.dto.Dtos.CreateConsentRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/consent")
@RequiredArgsConstructor
public class ConsentController {
    private final ConsentService consent;
    private final CurrentUserService current;

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ConsentView create(Authentication a, @Valid @RequestBody CreateConsentRequest r) {
        return consent.create(current.requireRole(a, Role.RECRUITER), r);
    }

    /** Candidate: incoming requests. Recruiter: outgoing requests. */
    @GetMapping("/requests")
    public List<ConsentView> list(Authentication a) {
        return consent.forUser(current.requireRole(a, Role.CANDIDATE, Role.RECRUITER));
    }

    @PostMapping("/requests/{id}/approve")
    public ConsentView approve(Authentication a, @PathVariable UUID id) {
        return consent.respond(current.requireRole(a, Role.CANDIDATE), id, ConsentStatus.APPROVED);
    }

    @PostMapping("/requests/{id}/deny")
    public ConsentView deny(Authentication a, @PathVariable UUID id) {
        return consent.respond(current.requireRole(a, Role.CANDIDATE), id, ConsentStatus.DENIED);
    }

    @PostMapping("/requests/{id}/revoke")
    public ConsentView revoke(Authentication a, @PathVariable UUID id) {
        return consent.respond(current.requireRole(a, Role.CANDIDATE), id, ConsentStatus.REVOKED);
    }

    @GetMapping("/candidate-check")
    public CandidateCheck check(Authentication a, @RequestParam String candidateEmail) {
        return consent.check(current.requireRole(a, Role.RECRUITER), candidateEmail);
    }
}
