export type Role = 'CANDIDATE' | 'RECRUITER' | 'COORDINATOR';
export type CandidateStatus = 'OFFERED' | 'ACCEPTED' | 'DECLINED' | 'WITHDRAWN' | 'JOINED';
export type VerificationStatus = 'PENDING_VERIFICATION' | 'VERIFIED' | 'REJECTED' | 'EXPIRED';
export type ConsentScope = 'EXISTENCE_ONLY' | 'FULL_COMPENSATION';
export type ConsentStatus = 'PENDING' | 'APPROVED' | 'DENIED' | 'REVOKED';
export type FraudTargetType = 'OFFER' | 'OFFER_LETTER' | 'CANDIDATE' | 'RECRUITER' | 'ORGANIZATION';
export type FraudReportStatus = 'OPEN' | 'UNDER_REVIEW' | 'CONFIRMED_FRAUD' | 'DISMISSED';
export type BlacklistTargetType = 'CANDIDATE' | 'RECRUITER' | 'ORGANIZATION';
export type AppealStatus = 'PENDING' | 'UPHELD' | 'OVERTURNED';

export interface User {
  id: string;
  email: string;
  fullName: string;
  role: Role;
  organizationId: string | null;
  organizationName: string | null;
  organizationVerified: boolean;
  blacklisted: boolean;
}

export interface AuthResponse {
  token: string;
  user: User;
}

export interface Organization {
  id: string;
  name: string;
  domain: string;
  type: 'EMPLOYER' | 'UNIVERSITY';
  verified: boolean;
  blacklisted: boolean;
  createdAt: string;
}

export interface Extracted {
  provider: string;
  model?: string | null;
  company?: string | null;
  role?: string | null;
  currency?: string | null;
  ctc?: number | null;
  fixed?: number | null;
  variable?: number | null;
}

export interface Letter {
  id: string;
  fileName: string;
  contentType: string;
  fileSize: number;
  sha256Hash: string;
  verificationStatus: VerificationStatus;
  extracted: Extracted | null;
  fraudScore: number;
  fraudSignals: string[];
  duplicateOfOfferId: string | null;
  duplicateOfOfferCode: string | null;
  verifiedByUserId: string | null;
  verifiedAt: string | null;
  rejectionReason: string | null;
  uploadedAt: string;
}

export interface Offer {
  id: string;
  offerCode: string;
  candidateId: string;
  candidateName: string | null;
  candidateEmail: string | null;
  organizationId: string;
  organizationName: string | null;
  organizationVerified: boolean;
  issuedByRecruiterId: string | null;
  issuedDirectly: boolean;
  roleTitle: string;
  ctcAmount: number | null;
  fixedAmount: number | null;
  variableAmount: number | null;
  currency: string;
  candidateStatus: CandidateStatus;
  issuedAt: string;
  expiresAt: string | null;
  letter: Letter | null;
}

export interface AuditEntry {
  sequenceNumber: number;
  eventType: string;
  entityType: string;
  entityId: string;
  actorId: string | null;
  payloadHash: string;
  previousHash: string;
  entryHash: string;
  createdAt: string;
}

export interface PublicVerification {
  found: boolean;
  message?: string;
  offerCode?: string;
  organizationName?: string;
  organizationVerified?: boolean;
  roleTitle?: string;
  verificationStatus?: VerificationStatus;
  candidateStatus?: CandidateStatus;
  sha256Hash?: string;
  issuedAt?: string;
  verifiedAt?: string;
  expiresAt?: string;
  issuedDirectly?: boolean;
  auditTrail?: AuditEntry[];
}

export interface LedgerVerification {
  valid: boolean;
  totalEntries: number;
  latestHash?: string;
  firstInvalidSequence?: number;
  message?: string;
}

export interface ConsentRequest {
  id: string;
  recruiterId: string;
  recruiterName: string | null;
  recruiterEmail: string | null;
  organizationName: string | null;
  candidateId: string;
  candidateName: string | null;
  candidateEmail: string | null;
  scope: ConsentScope;
  status: ConsentStatus;
  requestedAt: string;
  respondedAt: string | null;
}

export interface VerifiedOffer {
  offerCode: string;
  organizationName: string | null;
  roleTitle: string;
  ctcAmount: number | null;
  fixedAmount: number | null;
  variableAmount: number | null;
  currency: string;
  candidateStatus: CandidateStatus;
  verifiedAt: string | null;
}

export interface CandidateCheck {
  hasConsent: boolean;
  scope?: ConsentScope;
  holdsVerifiedOffer?: boolean;
  verifiedOfferCount?: number;
  offers?: VerifiedOffer[];
}

export interface TransparencyStat {
  organizationId: string;
  organizationName: string;
  roleTitle: string;
  currency: string;
  verifiedCount: number;
  minCtc: number;
  medianCtc: number;
  maxCtc: number;
  avgFixed: number | null;
  avgVariable: number | null;
}

export interface TransparencyResponse {
  totalVerifiedOffers: number;
  organizationCount: number;
  stats: TransparencyStat[];
}

export interface FraudReport {
  id: string;
  reporterId: string;
  reporterName: string | null;
  targetType: FraudTargetType;
  targetId: string;
  targetLabel: string | null;
  reason: string;
  evidenceText: string | null;
  status: FraudReportStatus;
  reviewedByCoordinatorId: string | null;
  decisionReason: string | null;
  createdAt: string;
  reviewedAt: string | null;
}

export interface BlacklistEntry {
  id: string;
  targetType: BlacklistTargetType;
  targetId: string;
  targetLabel: string | null;
  fraudReportId: string;
  reason: string;
  active: boolean;
  createdByCoordinatorId: string;
  createdAt: string;
}

export interface Appeal {
  id: string;
  blacklistEntryId: string;
  targetType: BlacklistTargetType | null;
  targetLabel: string | null;
  appellantId: string;
  appellantName: string | null;
  explanation: string;
  status: AppealStatus;
  resolvedByCoordinatorId: string | null;
  decisionReason: string | null;
  createdAt: string;
  resolvedAt: string | null;
}
