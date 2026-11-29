package com.offertrust.web;

import com.offertrust.service.LedgerService;
import com.offertrust.service.OfferService;
import com.offertrust.service.TransparencyService;
import com.offertrust.service.analysis.OfferAnalysisService;
import com.offertrust.web.dto.Dtos.LedgerVerification;
import com.offertrust.web.dto.Dtos.PublicVerification;
import com.offertrust.web.dto.Dtos.TransparencyResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/** Unauthenticated endpoints: Offer ID lookup, file-hash lookup, transparency stats, ledger integrity, health. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PublicController {
    private final OfferService offers;
    private final TransparencyService transparency;
    private final LedgerService ledger;
    private final OfferAnalysisService analysis;

    @GetMapping("/verify/{offerCode}")
    public PublicVerification verify(@PathVariable String offerCode) {
        return offers.publicLookup(offerCode);
    }

    /** Upload any file: answers whether its SHA-256 matches a registered Offer Letter. Nothing is stored. */
    @PostMapping(value = "/verify/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PublicVerification verifyFile(@RequestPart("file") MultipartFile file) {
        return offers.publicLookupByFile(OfferController.incoming(file).data());
    }

    @GetMapping("/transparency/stats")
    public TransparencyResponse stats() {
        return transparency.stats();
    }

    @GetMapping("/ledger/verify")
    public LedgerVerification ledgerVerify() {
        return ledger.verify();
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP", "analysisProviders", analysis.enabledProviders());
    }
}
