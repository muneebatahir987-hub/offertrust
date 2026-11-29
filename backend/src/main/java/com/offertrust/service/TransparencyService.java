package com.offertrust.service;

import com.offertrust.domain.Offer;
import com.offertrust.domain.OfferLetter;
import com.offertrust.domain.Organization;
import com.offertrust.domain.VerificationStatus;
import com.offertrust.repo.OfferLetterRepository;
import com.offertrust.repo.OfferRepository;
import com.offertrust.repo.OrganizationRepository;
import com.offertrust.web.dto.Dtos.TransparencyResponse;
import com.offertrust.web.dto.Dtos.TransparencyStat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Privacy-preserving aggregates over VERIFIED Offers only (spec §4C).
 * Never returns candidate identities or Offer Letter bytes.
 */
@Service
@RequiredArgsConstructor
public class TransparencyService {
    private final OfferLetterRepository letters;
    private final OfferRepository offers;
    private final OrganizationRepository orgs;

    private record Key(UUID orgId, String role, String currency) {}

    @Transactional(readOnly = true)
    public TransparencyResponse stats() {
        Set<UUID> verifiedOfferIds = letters.findByVerificationStatus(VerificationStatus.VERIFIED).stream()
                .map(OfferLetter::getOfferId).collect(Collectors.toSet());
        List<Offer> verified = offers.findAllById(verifiedOfferIds).stream()
                .filter(o -> o.getCtcAmount() != null).toList();
        Map<UUID, Organization> orgMap = orgs.findAll().stream()
                .collect(Collectors.toMap(Organization::getId, o -> o));

        Map<Key, List<Offer>> groups = verified.stream().collect(Collectors.groupingBy(
                o -> new Key(o.getOrganizationId(), o.getRoleTitle().trim(), o.getCurrency())));

        List<TransparencyStat> stats = new ArrayList<>();
        groups.forEach((k, list) -> {
            List<BigDecimal> ctcs = list.stream().map(Offer::getCtcAmount).sorted().toList();
            Organization org = orgMap.get(k.orgId());
            stats.add(new TransparencyStat(k.orgId(), org == null ? "Unknown" : org.getName(), k.role(), k.currency(),
                    list.size(), ctcs.get(0), median(ctcs), ctcs.get(ctcs.size() - 1),
                    avg(list.stream().map(Offer::getFixedAmount).filter(Objects::nonNull).toList()),
                    avg(list.stream().map(Offer::getVariableAmount).filter(Objects::nonNull).toList())));
        });
        stats.sort(Comparator.comparing(TransparencyStat::organizationName).thenComparing(TransparencyStat::roleTitle));
        long orgCount = stats.stream().map(TransparencyStat::organizationId).distinct().count();
        return new TransparencyResponse(verified.size(), orgCount, stats);
    }

    static BigDecimal median(List<BigDecimal> sorted) {
        int n = sorted.size();
        if (n % 2 == 1) return sorted.get(n / 2);
        return sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
    }

    static BigDecimal avg(List<BigDecimal> values) {
        if (values.isEmpty()) return null;
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
    }
}
