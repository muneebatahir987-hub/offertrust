package com.offertrust.service;

import com.offertrust.config.ApiException;
import com.offertrust.config.JwtService;
import com.offertrust.domain.Organization;
import com.offertrust.domain.OrganizationType;
import com.offertrust.domain.Role;
import com.offertrust.domain.User;
import com.offertrust.repo.OrganizationRepository;
import com.offertrust.repo.UserRepository;
import com.offertrust.web.dto.Dtos.AuthResponse;
import com.offertrust.web.dto.Dtos.LoginRequest;
import com.offertrust.web.dto.Dtos.RegisterRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository users;
    private final OrganizationRepository orgs;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final ViewMapper views;

    /**
     * Self-registration for Candidates and Recruiters (Coordinators are provisioned by seed/ops).
     * A Recruiter joins an existing Organization by id, or creates a new unverified one; the Recruiter's email
     * domain must match the Organization's domain.
     */
    @Transactional
    public AuthResponse register(RegisterRequest r) {
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (r.role() == Role.COORDINATOR) throw ApiException.forbidden("Coordinator accounts cannot self-register");
        if (users.existsByEmailIgnoreCase(email)) throw ApiException.conflict("An account with this email already exists");

        User u = new User();
        u.setEmail(email);
        u.setFullName(r.fullName().trim());
        u.setPasswordHash(encoder.encode(r.password()));
        u.setRole(r.role());

        if (r.role() == Role.RECRUITER) {
            Organization org;
            if (r.organizationId() != null) {
                org = orgs.findById(r.organizationId()).orElseThrow(() -> ApiException.notFound("Organization not found"));
            } else {
                if (blank(r.organizationName()) || blank(r.organizationDomain())) {
                    throw ApiException.badRequest("Recruiters must choose an Organization or provide organizationName and organizationDomain");
                }
                String domain = normalizeDomain(r.organizationDomain());
                org = orgs.findByDomainIgnoreCase(domain).orElseGet(() -> {
                    Organization o = new Organization();
                    o.setName(r.organizationName().trim());
                    o.setDomain(domain);
                    o.setType(r.organizationType() == null ? OrganizationType.EMPLOYER : r.organizationType());
                    o.setVerified(false);
                    return orgs.save(o);
                });
            }
            String emailDomain = email.substring(email.indexOf('@') + 1);
            if (!emailDomain.equalsIgnoreCase(org.getDomain()) && !emailDomain.endsWith("." + org.getDomain())) {
                throw ApiException.badRequest("Recruiter email must belong to the Organization domain @" + org.getDomain());
            }
            u.setOrganizationId(org.getId());
        }
        users.save(u);
        return new AuthResponse(jwt.issue(u), views.user(u));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest r) {
        User u = users.findByEmailIgnoreCase(r.email().trim())
                .filter(x -> encoder.matches(r.password(), x.getPasswordHash()))
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));
        if (r.role() != null && r.role() != u.getRole()) {
            throw ApiException.forbidden("This account is registered as a " + label(u.getRole())
                    + ". Choose \"" + label(u.getRole()) + "\" to sign in.");
        }
        return new AuthResponse(jwt.issue(u), views.user(u));
    }

    private static String label(Role role) {
        return switch (role) {
            case CANDIDATE -> "Candidate";
            case RECRUITER -> "Recruiter";
            case COORDINATOR -> "Coordinator";
        };
    }

    public static String normalizeDomain(String d) {
        String s = d.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        int slash = s.indexOf('/');
        return slash >= 0 ? s.substring(0, slash) : s;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
