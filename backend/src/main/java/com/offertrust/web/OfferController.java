package com.offertrust.web;

import com.offertrust.config.ApiException;
import com.offertrust.domain.OfferLetter;
import com.offertrust.domain.Role;
import com.offertrust.domain.User;
import com.offertrust.service.CurrentUserService;
import com.offertrust.service.OfferService;
import com.offertrust.service.OfferService.IncomingFile;
import com.offertrust.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/offers")
@RequiredArgsConstructor
public class OfferController {
    private final OfferService offers;
    private final CurrentUserService current;

    /** Direct Recruiter issuance (JSON body). A summary PDF Offer Letter is generated. */
    @PostMapping(value = "/issue", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OfferView issueJson(Authentication a, @Valid @RequestBody IssueOfferRequest r) {
        return offers.issue(current.requireRole(a, Role.RECRUITER), r, null);
    }

    /** Direct Recruiter issuance (multipart form fields + optional {@code file} to attach instead of generating). */
    @PostMapping(value = "/issue", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OfferView issueMultipart(Authentication a, @Valid @ModelAttribute IssueOfferRequest r,
                                    @RequestPart(value = "file", required = false) MultipartFile file) {
        return offers.issue(current.requireRole(a, Role.RECRUITER), r, file == null || file.isEmpty() ? null : incoming(file));
    }

    /** AI-drafted letter body for the Recruiter to review/edit before issuing (Adaption AI → Gemini → template). */
    @PostMapping("/draft-letter")
    public DraftLetterResponse draftLetter(Authentication a, @Valid @RequestBody DraftLetterRequest r) {
        return offers.draftLetter(current.requireRole(a, Role.RECRUITER), r);
    }

    /** Candidate upload: multipart {@code file} + form fields (organizationId required). */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OfferView upload(Authentication a, @Valid @ModelAttribute UploadOfferRequest r,
                            @RequestPart("file") MultipartFile file) {
        return offers.upload(current.requireRole(a, Role.CANDIDATE), r, incoming(file));
    }

    @GetMapping("/mine")
    public List<OfferView> mine(Authentication a) {
        return offers.forCandidate(current.requireRole(a, Role.CANDIDATE));
    }

    @GetMapping("/organization")
    public List<OfferView> organization(Authentication a) {
        return offers.forOrganization(current.requireRole(a, Role.RECRUITER));
    }

    @GetMapping("/pending")
    public List<OfferView> pending(Authentication a) {
        return offers.pending(current.requireRole(a, Role.RECRUITER, Role.COORDINATOR));
    }

    @PostMapping("/letters/{letterId}/verify")
    public OfferView verify(Authentication a, @PathVariable UUID letterId) {
        return offers.verify(current.requireRole(a, Role.RECRUITER, Role.COORDINATOR), letterId);
    }

    @PostMapping("/letters/{letterId}/reject")
    public OfferView reject(Authentication a, @PathVariable UUID letterId, @Valid @RequestBody RejectRequest r) {
        return offers.reject(current.requireRole(a, Role.RECRUITER, Role.COORDINATOR), letterId, r.reason());
    }

    @GetMapping("/letters/{letterId}/file")
    public ResponseEntity<byte[]> file(Authentication a, @PathVariable UUID letterId) {
        User u = current.require(a);
        OfferLetter l = offers.letterForDownload(u, letterId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(l.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(l.getFileName()).build().toString())
                .body(l.getFileData());
    }

    @PatchMapping("/{offerId}/status")
    public OfferView status(Authentication a, @PathVariable UUID offerId, @Valid @RequestBody UpdateStatusRequest r) {
        return offers.updateStatus(current.requireRole(a, Role.CANDIDATE), offerId, r.status());
    }

    static IncomingFile incoming(MultipartFile f) {
        if (f == null || f.isEmpty()) throw ApiException.badRequest("A non-empty file is required");
        try {
            return new IncomingFile(f.getOriginalFilename(), f.getContentType(), f.getBytes());
        } catch (IOException e) {
            throw ApiException.badRequest("Could not read uploaded file");
        }
    }
}
