# OfferTrust

A transparent, consent-based recruitment offer verification and fraud-reporting platform.

## Language

### Actors

**Candidate**:
A job or internship seeker who receives, uploads, and manages **Offers** and controls **Consent Requests**.
_Avoid_: Student, Applicant

**Organization**:
A verified employer or educational institution whose **Recruiters** issue and verify **Offers**.
_Avoid_: Company, Employer

**Recruiter**:
A verified member acting on behalf of an **Organization** to issue **Offers**, verify **Offer Letters**, and request candidate compensation visibility.
_Avoid_: HR, HR professional

**Coordinator**:
A campus placement coordinator or platform administrator who verifies **Organizations**, reviews **Fraud Reports**, and manages **Blacklist** decisions and appeals.
_Avoid_: Admin, Moderator

### Core Domain

**Offer**:
A structured employment or internship record issued to a **Candidate** by an **Organization**, containing role, compensation (CTC, fixed, variable), and candidate lifecycle status (`Offered`, `Accepted`, `Declined`, `Withdrawn`, `Joined`).
_Avoid_: Job offer, Placement

**Offer Letter**:
A document artifact (PDF or image) representing an **Offer**, carrying a unique offer ID, SHA-256 hash, and verification status (`Pending Verification`, `Verified`, `Rejected`, `Expired`).
_Avoid_: Document, Letter, PDF

**Consent Request**:
An explicit, revocable permission request from a **Recruiter** to a **Candidate** to view whether the **Candidate** holds other verified **Offers** and optionally their compensation breakdown.
_Avoid_: Visibility toggle, Access grant

### Trust, Fraud & Accountability

**Audit Entry**:
A tamper-evident, SHA-256 hash-chained record in the verification ledger capturing an **Offer**, **Offer Letter**, or **Blacklist Entry** event linked to its preceding entry hash.
_Avoid_: Log, Blockchain transaction

**Fraud Report**:
A formal allegation with supporting evidence filed against an **Offer**, **Offer Letter**, **Candidate**, **Recruiter**, or **Organization** for **Coordinator** investigation.
_Avoid_: Flag, Complaint

**Blacklist Entry**:
An active restriction placed on a **Candidate**, **Recruiter**, or **Organization** following a confirmed **Fraud Report**, blocking offer issuance or verification.
_Avoid_: Ban, Suspension

**Appeal**:
A formal explanation and challenge submitted by an entity subject to a **Blacklist Entry** for **Coordinator** review (`Upheld` or `Overturned`).
_Avoid_: Dispute, Review request
