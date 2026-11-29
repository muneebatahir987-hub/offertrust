package com.offertrust.web;

import com.offertrust.domain.Role;
import com.offertrust.service.CurrentUserService;
import com.offertrust.service.FraudService;
import com.offertrust.service.LedgerService;
import com.offertrust.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FraudController {
    private final FraudService fraud;
    private final LedgerService ledger;
    private final CurrentUserService current;

    // ---- Fraud Reports
    @PostMapping("/fraud-reports")
    @ResponseStatus(HttpStatus.CREATED)
    public FraudReportView file(Authentication a, @Valid @RequestBody CreateFraudReportRequest r) {
        return fraud.file(current.require(a), r);
    }

    /** Coordinator: all reports. Others: reports they filed. */
    @GetMapping("/fraud-reports")
    public List<FraudReportView> reports(Authentication a) {
        return fraud.list(current.require(a));
    }

    @PatchMapping("/fraud-reports/{id}")
    public FraudReportView review(Authentication a, @PathVariable UUID id, @Valid @RequestBody ReviewFraudReportRequest r) {
        return fraud.review(current.requireRole(a, Role.COORDINATOR), id, r);
    }

    // ---- Blacklist
    @PostMapping("/blacklist")
    @ResponseStatus(HttpStatus.CREATED)
    public BlacklistView blacklist(Authentication a, @Valid @RequestBody CreateBlacklistRequest r) {
        return fraud.createBlacklist(current.requireRole(a, Role.COORDINATOR), r);
    }

    /** Coordinator: all entries. Others: entries targeting themselves or their Organization. */
    @GetMapping("/blacklist")
    public List<BlacklistView> blacklistEntries(Authentication a) {
        return fraud.listBlacklist(current.require(a));
    }

    // ---- Appeals
    @PostMapping("/appeals")
    @ResponseStatus(HttpStatus.CREATED)
    public AppealView appeal(Authentication a, @Valid @RequestBody CreateAppealRequest r) {
        return fraud.appeal(current.require(a), r);
    }

    @GetMapping("/appeals")
    public List<AppealView> appeals(Authentication a) {
        return fraud.listAppeals(current.require(a));
    }

    @PostMapping("/appeals/{id}/resolve")
    public AppealView resolve(Authentication a, @PathVariable UUID id, @Valid @RequestBody ResolveAppealRequest r) {
        return fraud.resolve(current.requireRole(a, Role.COORDINATOR), id, r);
    }

    // ---- Ledger (full inspection)
    @GetMapping("/ledger/entries")
    public List<AuditEntryView> ledgerEntries(Authentication a, @RequestParam(defaultValue = "200") int limit) {
        current.requireRole(a, Role.COORDINATOR);
        return ledger.recent(limit);
    }
}
