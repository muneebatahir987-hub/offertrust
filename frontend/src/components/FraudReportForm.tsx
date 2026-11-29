import { useState } from 'react';
import { Flag } from 'lucide-react';
import { api } from '../lib/api';
import type { FraudTargetType } from '../lib/types';
import { Feedback, useAction } from './ui';

const hints: Record<FraudTargetType, string> = {
  OFFER: 'Offer ID, e.g. OT-2026-8F3A1C',
  OFFER_LETTER: 'Offer ID of the letter, e.g. OT-2026-8F3A1C',
  CANDIDATE: 'Candidate email',
  RECRUITER: 'Recruiter email',
  ORGANIZATION: 'Organization domain, e.g. quickhire-jobs.biz',
};

export function FraudReportForm({ onFiled, defaultType = 'ORGANIZATION', defaultReference = '' }: {
  onFiled?: () => void; defaultType?: FraudTargetType; defaultReference?: string;
}) {
  const [targetType, setTargetType] = useState<FraudTargetType>(defaultType);
  const [ref, setRef] = useState(defaultReference);
  const [reason, setReason] = useState('');
  const [evidence, setEvidence] = useState('');
  const a = useAction();

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const r = await a.run(
      () => api.fileFraudReport({ targetType, targetReference: ref.trim(), reason, evidenceText: evidence || undefined }),
      'Fraud Report filed. A Coordinator will review it.',
    );
    if (r) {
      setRef('');
      setReason('');
      setEvidence('');
      onFiled?.();
    }
  };

  return (
    <form onSubmit={submit} className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        <div>
          <label className="label">Target type</label>
          <select className="input" value={targetType} onChange={(e) => setTargetType(e.target.value as FraudTargetType)}>
            <option value="ORGANIZATION">Organization</option>
            <option value="RECRUITER">Recruiter</option>
            <option value="CANDIDATE">Candidate</option>
            <option value="OFFER">Offer</option>
            <option value="OFFER_LETTER">Offer Letter</option>
          </select>
        </div>
        <div className="sm:col-span-2">
          <label className="label">Target</label>
          <input className="input" required value={ref} onChange={(e) => setRef(e.target.value)} placeholder={hints[targetType]} />
        </div>
      </div>
      <div>
        <label className="label">Reason</label>
        <input className="input" required maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)}
          placeholder="e.g. Asked for a registration fee before joining" />
      </div>
      <div>
        <label className="label">Evidence</label>
        <textarea className="input min-h-[80px]" maxLength={4000} value={evidence} onChange={(e) => setEvidence(e.target.value)}
          placeholder="Emails, phone numbers, payment requests, links…" />
      </div>
      <Feedback error={a.error} success={a.success} />
      <button className="btn-danger" disabled={a.busy}>
        <Flag className="h-4 w-4" /> {a.busy ? 'Filing…' : 'File Fraud Report'}
      </button>
    </form>
  );
}
