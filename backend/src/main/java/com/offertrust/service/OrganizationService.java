package com.offertrust.service;

import com.offertrust.config.ApiException;
import com.offertrust.domain.Organization;
import com.offertrust.domain.OrganizationType;
import com.offertrust.repo.OrganizationRepository;
import com.offertrust.web.dto.Dtos.CreateOrganizationRequest;
import com.offertrust.web.dto.Dtos.OrganizationView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizationService {
    private final OrganizationRepository orgs;
    private final ViewMapper views;

    @Transactional(readOnly = true)
    public List<OrganizationView> list() {
        return orgs.findAllByOrderByNameAsc().stream().map(views::org).toList();
    }

    @Transactional
    public OrganizationView create(CreateOrganizationRequest r, boolean verified) {
        String domain = AuthService.normalizeDomain(r.domain());
        if (orgs.findByDomainIgnoreCase(domain).isPresent()) throw ApiException.conflict("Organization with domain " + domain + " exists");
        Organization o = new Organization();
        o.setName(r.name().trim());
        o.setDomain(domain);
        o.setType(r.type() == null ? OrganizationType.EMPLOYER : r.type());
        o.setVerified(verified);
        return views.org(orgs.save(o));
    }

    @Transactional
    public OrganizationView setVerified(UUID id, boolean verified) {
        Organization o = orgs.findById(id).orElseThrow(() -> ApiException.notFound("Organization not found"));
        o.setVerified(verified);
        return views.org(orgs.save(o));
    }
}
