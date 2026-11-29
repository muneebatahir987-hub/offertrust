import type {
  Appeal, AuthResponse, BlacklistEntry, CandidateCheck, CandidateStatus, ConsentRequest, ConsentScope,
  FraudReport, FraudReportStatus, FraudTargetType, LedgerVerification, Offer, Organization,
  PublicVerification, TransparencyResponse, User, AuditEntry, AppealStatus, BlacklistTargetType, Role,
} from './types';

// VITE_API_URL set → separate backend (e.g. Vercel + Render). Unset in a production build → same origin
// (single service: the backend serves this SPA). Unset in dev → local backend.
const configuredApi = import.meta.env.VITE_API_URL;
export const API_URL = (configuredApi ? configuredApi : import.meta.env.PROD ? '' : 'http://localhost:8080').replace(/\/$/, '');
const TOKEN_KEY = 'offertrust.token';

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
};

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  const token = tokenStore.get();
  if (token) headers.set('Authorization', `Bearer ${token}`);
  if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json');
  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, { ...init, headers });
  } catch {
    throw new ApiError(0, `Cannot reach the OfferTrust API at ${API_URL}`);
  }
  if (!res.ok) {
    let message = `${res.status} ${res.statusText}`;
    try {
      const body = await res.json();
      if (body?.message) message = body.message;
    } catch {
      /* non-JSON error */
    }
    if (res.status === 401 && token) tokenStore.clear();
    throw new ApiError(res.status, message);
  }
  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

const json = (body: unknown) => JSON.stringify(body);

function form(fields: Record<string, string | number | null | undefined>, file?: File | null): FormData {
  const fd = new FormData();
  Object.entries(fields).forEach(([k, v]) => {
    if (v !== null && v !== undefined && v !== '') fd.append(k, String(v));
  });
  if (file) fd.append('file', file);
  return fd;
}

export const api = {
  // auth
  login: (email: string, password: string, role?: Role) =>
    request<AuthResponse>('/api/auth/login', { method: 'POST', body: json({ email, password, role }) }),
  register: (body: {
    email: string; password: string; fullName: string; role: Role;
    organizationId?: string; organizationName?: string; organizationDomain?: string;
  }) => request<AuthResponse>('/api/auth/register', { method: 'POST', body: json(body) }),
  me: () => request<User>('/api/auth/me'),

  // organizations
  organizations: () => request<Organization[]>('/api/organizations'),
  createOrganization: (name: string, domain: string, type: 'EMPLOYER' | 'UNIVERSITY') =>
    request<Organization>('/api/organizations', { method: 'POST', body: json({ name, domain, type }) }),
  setOrganizationVerified: (id: string, verified: boolean) =>
    request<Organization>(`/api/organizations/${id}/verify`, { method: 'PATCH', body: json({ verified }) }),

  // offers
  issueOffer: (fields: {
    candidateEmail: string; roleTitle: string; ctcAmount: number; fixedAmount: number; variableAmount: number;
    currency?: string; expiresAt?: string; letterBody?: string;
  }, file?: File | null) =>
    request<Offer>('/api/offers/issue', { method: 'POST', body: form(fields, file) }),
  draftLetter: (body: {
    candidateEmail: string; roleTitle: string; ctcAmount: number; fixedAmount: number; variableAmount: number;
    currency?: string; joiningDate?: string; expiresAt?: string; location?: string; notes?: string;
  }) => request<{ provider: string; model: string | null; text: string }>('/api/offers/draft-letter', {
    method: 'POST', body: json(body),
  }),
  uploadOffer: (fields: {
    organizationId?: string; organizationName?: string; organizationDomain?: string; roleTitle?: string; ctcAmount?: string; fixedAmount?: string; variableAmount?: string;
    currency?: string; expiresAt?: string;
  }, file: File) => request<Offer>('/api/offers/upload', { method: 'POST', body: form(fields, file) }),
  myOffers: () => request<Offer[]>('/api/offers/mine'),
  organizationOffers: () => request<Offer[]>('/api/offers/organization'),
  pendingOffers: () => request<Offer[]>('/api/offers/pending'),
  verifyLetter: (letterId: string) => request<Offer>(`/api/offers/letters/${letterId}/verify`, { method: 'POST' }),
  rejectLetter: (letterId: string, reason: string) =>
    request<Offer>(`/api/offers/letters/${letterId}/reject`, { method: 'POST', body: json({ reason }) }),
  updateStatus: (offerId: string, status: CandidateStatus) =>
    request<Offer>(`/api/offers/${offerId}/status`, { method: 'PATCH', body: json({ status }) }),
  async openLetter(letterId: string) {
    const token = tokenStore.get();
    const res = await fetch(`${API_URL}/api/offers/letters/${letterId}/file`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    if (!res.ok) throw new ApiError(res.status, 'Could not open Offer Letter');
    const url = URL.createObjectURL(await res.blob());
    window.open(url, '_blank', 'noopener');
    setTimeout(() => URL.revokeObjectURL(url), 60_000);
  },

  // public
  verifyOffer: (code: string) => request<PublicVerification>(`/api/verify/${encodeURIComponent(code.trim())}`),
  verifyFile: (file: File) => request<PublicVerification>('/api/verify/file', { method: 'POST', body: form({}, file) }),
  transparency: () => request<TransparencyResponse>('/api/transparency/stats'),
  ledgerVerify: () => request<LedgerVerification>('/api/ledger/verify'),
  ledgerEntries: (limit = 200) => request<AuditEntry[]>(`/api/ledger/entries?limit=${limit}`),
  health: () => request<{ status: string; analysisProviders: string[] }>('/api/health'),

  // consent
  requestConsent: (candidateEmail: string, scope: ConsentScope) =>
    request<ConsentRequest>('/api/consent/requests', { method: 'POST', body: json({ candidateEmail, scope }) }),
  consentRequests: () => request<ConsentRequest[]>('/api/consent/requests'),
  respondConsent: (id: string, action: 'approve' | 'deny' | 'revoke') =>
    request<ConsentRequest>(`/api/consent/requests/${id}/${action}`, { method: 'POST' }),
  candidateCheck: (candidateEmail: string) =>
    request<CandidateCheck>(`/api/consent/candidate-check?candidateEmail=${encodeURIComponent(candidateEmail)}`),

  // fraud
  fileFraudReport: (body: {
    targetType: FraudTargetType; targetId?: string; targetReference?: string; reason: string; evidenceText?: string;
  }) => request<FraudReport>('/api/fraud-reports', { method: 'POST', body: json(body) }),
  fraudReports: () => request<FraudReport[]>('/api/fraud-reports'),
  reviewFraudReport: (id: string, status: FraudReportStatus, decisionReason: string) =>
    request<FraudReport>(`/api/fraud-reports/${id}`, { method: 'PATCH', body: json({ status, decisionReason }) }),
  createBlacklist: (fraudReportId: string, reason: string, targetType?: BlacklistTargetType) =>
    request<BlacklistEntry>('/api/blacklist', { method: 'POST', body: json({ fraudReportId, reason, targetType }) }),
  blacklist: () => request<BlacklistEntry[]>('/api/blacklist'),
  submitAppeal: (blacklistEntryId: string, explanation: string) =>
    request<Appeal>('/api/appeals', { method: 'POST', body: json({ blacklistEntryId, explanation }) }),
  appeals: () => request<Appeal[]>('/api/appeals'),
  resolveAppeal: (id: string, status: AppealStatus, decisionReason: string) =>
    request<Appeal>(`/api/appeals/${id}/resolve`, { method: 'POST', body: json({ status, decisionReason }) }),
};
