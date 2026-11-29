package com.offertrust.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offertrust.domain.*;
import com.offertrust.repo.OfferLetterRepository;
import com.offertrust.repo.OfferRepository;
import com.offertrust.repo.OrganizationRepository;
import com.offertrust.repo.UserRepository;
import com.offertrust.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Maps entities to API views. Never exposes password hashes or raw Offer Letter bytes. */
@Component
@RequiredArgsConstructor
public class ViewMapper {
    private final UserRepository users;
    private final OrganizationRepository orgs;
    private final OfferRepository offers;
    private final OfferLetterRepository letters;
    private final ObjectMapper mapper;

    public UserView user(User u) {
        Organization org = u.getOrganizationId() == null ? null : orgs.findById(u.getOrganizationId()).orElse(null);
        return new UserView(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getOrganizationId(),
                org == null ? null : org.getName(), org != null && org.isVerified(), u.isBlacklisted());
    }

    public OrganizationView org(Organization o) {
        return new OrganizationView(o.getId(), o.getName(), o.getDomain(), o.getType(), o.isVerified(),
                o.isBlacklisted(), o.getCreatedAt());
    }

    public List<OfferView> offers(List<Offer> list) {
        if (list.isEmpty()) return List.of();
        Map<UUID, OfferLetter> byOffer = new HashMap<>();
        for (OfferLetter l : letters.findByOfferIdIn(list.stream().map(Offer::getId).toList())) {
            byOffer.merge(l.getOfferId(), l, (a, b) -> a.getUploadedAt().isAfter(b.getUploadedAt()) ? a : b);
        }
        Map<UUID, Organization> orgMap = orgs.findAllById(list.stream().map(Offer::getOrganizationId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Organization::getId, Function.identity()));
        Map<UUID, User> userMap = users.findAllById(list.stream().map(Offer::getCandidateId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        return list.stream().map(o -> offer(o, byOffer.get(o.getId()), orgMap.get(o.getOrganizationId()),
                userMap.get(o.getCandidateId()))).toList();
    }

    public OfferView offer(Offer o, OfferLetter l) {
        return offer(o, l, orgs.findById(o.getOrganizationId()).orElse(null), users.findById(o.getCandidateId()).orElse(null));
    }

    private OfferView offer(Offer o, OfferLetter l, Organization org, User candidate) {
        return new OfferView(o.getId(), o.getOfferCode(), o.getCandidateId(),
                candidate == null ? null : candidate.getFullName(), candidate == null ? null : candidate.getEmail(),
                o.getOrganizationId(), org == null ? null : org.getName(), org != null && org.isVerified(),
                o.getIssuedByRecruiterId(), o.getIssuedByRecruiterId() != null, o.getRoleTitle(),
                o.getCtcAmount(), o.getFixedAmount(), o.getVariableAmount(), o.getCurrency(),
                o.getCandidateStatus(), o.getIssuedAt(), o.getExpiresAt(), l == null ? null : letter(l));
    }

    public LetterView letter(OfferLetter l) {
        String dupCode = l.getDuplicateOfOfferId() == null ? null
                : offers.findById(l.getDuplicateOfOfferId()).map(Offer::getOfferCode).orElse(null);
        return new LetterView(l.getId(), l.getFileName(), l.getContentType(), l.getFileSize(), l.getSha256Hash(),
                l.getVerificationStatus(), json(l.getExtractedJson()), l.getFraudScore(), signals(l.getFraudSignals()),
                l.getDuplicateOfOfferId(), dupCode, l.getVerifiedByUserId(), l.getVerifiedAt(), l.getRejectionReason(),
                l.getUploadedAt());
    }

    public String toJson(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode json(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return mapper.readTree(s);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> signals(String s) {
        if (s == null || s.isBlank()) return List.of();
        try {
            return mapper.readValue(s, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }
}
