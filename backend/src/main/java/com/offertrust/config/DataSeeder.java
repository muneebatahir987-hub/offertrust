package com.offertrust.config;

import com.offertrust.domain.*;
import com.offertrust.repo.OrganizationRepository;
import com.offertrust.repo.UserRepository;
import com.offertrust.service.ConsentService;
import com.offertrust.service.FraudService;
import com.offertrust.service.OfferService;
import com.offertrust.service.OfferService.IncomingFile;
import com.offertrust.service.PdfService;
import com.offertrust.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Idempotent demo data: runs only when the users table is empty and SEED_DEMO_DATA is true. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {
    public static final String DEMO_PASSWORD = "Demo@1234";

    private final OfferTrustProperties props;
    private final UserRepository users;
    private final OrganizationRepository orgs;
    private final PasswordEncoder encoder;
    private final OfferService offers;
    private final ConsentService consent;
    private final FraudService fraud;
    private final PdfService pdf;

    @Override
    public void run(String... args) {
        if (!props.seedDemoData() || users.count() > 0) return;
        log.info("Seeding OfferTrust demo data (password for all demo accounts: {})", DEMO_PASSWORD);

        user("coordinator@offertrust.demo", "Priya Natarajan (Coordinator)", Role.COORDINATOR, null);
        Organization acme = org("Acme Corp", "acme.demo", OrganizationType.EMPLOYER, true);
        Organization nimbus = org("Nimbus Labs", "nimbus.demo", OrganizationType.EMPLOYER, true);
        Organization quickhire = org("QuickHire Global", "quickhire-jobs.biz", OrganizationType.EMPLOYER, false);

        User acmeRecruiter = user("recruiter@acme.demo", "Riya Sharma", Role.RECRUITER, acme);
        User nimbusRecruiter = user("recruiter@nimbus.demo", "Daniel Okafor", Role.RECRUITER, nimbus);
        User alice = user("alice@student.demo", "Alice Fernandes", Role.CANDIDATE, null);
        User bob = user("bob@student.demo", "Bob Mehta", Role.CANDIDATE, null);

        LocalDate expiry = LocalDate.now().plusMonths(2);
        offers.issue(acmeRecruiter, new IssueOfferRequest(alice.getEmail(), "Software Engineer",
                bd(1_800_000), bd(1_500_000), bd(300_000), "INR", expiry, null), null);
        offers.issue(acmeRecruiter, new IssueOfferRequest(bob.getEmail(), "Software Engineer",
                bd(1_650_000), bd(1_400_000), bd(250_000), "INR", expiry, null), null);
        offers.issue(nimbusRecruiter, new IssueOfferRequest(bob.getEmail(), "Data Scientist",
                bd(1_600_000), bd(1_400_000), bd(200_000), "INR", expiry, null), null);
        offers.issue(nimbusRecruiter, new IssueOfferRequest(alice.getEmail(), "Data Analyst Intern",
                bd(600_000), bd(600_000), bd(0), "INR", expiry, null), null);

        // A Candidate-uploaded letter awaiting Nimbus verification (fixed + variable != CTC -> visible fraud signal)
        byte[] uploaded = pdf.render("Offer of Employment", List.of(
                "Company: Nimbus Labs",
                "Candidate: Alice Fernandes",
                "Role: Product Analyst",
                "CTC: 14,00,000 INR",
                "Fixed: 12,00,000 INR",
                "Variable: 3,00,000 INR",
                "Joining date: 2027-01-15",
                "HR contact: hr@nimbus.demo"));
        offers.upload(alice, new UploadOfferRequest(nimbus.getId(), null, null, null, null, null, null, null, expiry),
                new IncomingFile("nimbus-product-analyst-offer.pdf", "application/pdf", uploaded));

        ConsentView pending = consent.create(nimbusRecruiter, new CreateConsentRequest(alice.getEmail(), ConsentScope.FULL_COMPENSATION));
        ConsentView approved = consent.create(acmeRecruiter, new CreateConsentRequest(bob.getEmail(), ConsentScope.EXISTENCE_ONLY));
        consent.respond(bob, approved.id(), ConsentStatus.APPROVED);
        log.debug("Seeded pending consent {}", pending.id());

        fraud.file(bob, new CreateFraudReportRequest(FraudTargetType.ORGANIZATION, quickhire.getId(), null,
                "Asked for a refundable registration fee before issuing an offer",
                "Email from hr.quickhire@gmail.com requested INR 4,999 'security deposit' to confirm the internship."));
        log.info("Demo data seeded");
    }

    private User user(String email, String name, Role role, Organization org) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(name);
        u.setRole(role);
        u.setPasswordHash(encoder.encode(DEMO_PASSWORD));
        u.setOrganizationId(org == null ? null : org.getId());
        return users.save(u);
    }

    private Organization org(String name, String domain, OrganizationType type, boolean verified) {
        Organization o = new Organization();
        o.setName(name);
        o.setDomain(domain);
        o.setType(type);
        o.setVerified(verified);
        return orgs.save(o);
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }
}
