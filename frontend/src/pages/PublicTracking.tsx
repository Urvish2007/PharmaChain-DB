import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { AlertTriangle, Check, HelpCircle, Search, XOctagon, Clock } from 'lucide-react';
import api from '../api/client';
import { apiErrorMessage } from '../utils/apiError';
import Logo from '../components/brand/Logo';

interface TrackingResponse {
  serialNo: string;
  authenticityStatus: string;
  batchNo: number;
  productName: string;
  mfgDate: string;
  expDate: string;
  qcStatus: string;
}

type Verdict = {
  title: string;
  advice: string;
  tone: 'ok' | 'danger' | 'warn' | 'info';
  Icon: React.ComponentType<{ className?: string; strokeWidth?: number }>;
};

/** Maps the backend's authenticityStatus (SerializationService.trackMedicine) to what the patient sees. */
function verdictFor(status: string): Verdict {
  if (status === 'Authentic') {
    return { title: 'Authentic', advice: 'This pack matches a released batch that passed QC and is within its expiry date.', tone: 'ok', Icon: Check };
  }
  if (status.startsWith('Recalled')) {
    return { title: 'Recalled - do not use', advice: 'The manufacturer recalled this batch. Return it to your pharmacy.', tone: 'danger', Icon: XOctagon };
  }
  if (status.startsWith('Quarantined')) {
    return { title: 'Failed quality control', advice: 'This batch failed its lab tests and must not be used. Return it to your pharmacy.', tone: 'danger', Icon: XOctagon };
  }
  if (status.startsWith('Expired')) {
    return { title: 'Expired - do not use', advice: 'This pack is past its expiry date. Ask your pharmacist for a replacement.', tone: 'warn', Icon: Clock };
  }
  if (status.startsWith('Not yet released')) {
    return { title: 'Not released for sale', advice: 'This batch has not been released by Quality Assurance yet. It should not be on sale.', tone: 'warn', Icon: AlertTriangle };
  }
  return { title: 'Invalid / counterfeit', advice: 'No pack with this serial number exists in our records. Do not take it; report it to your pharmacist.', tone: 'warn', Icon: HelpCircle };
}

const TONES: Record<Verdict['tone'], { card: string; icon: string }> = {
  ok: { card: 'border-emerald-400/35 bg-emerald-400/[0.08]', icon: 'bg-emerald-400' },
  danger: { card: 'border-red-400/40 bg-red-400/[0.08]', icon: 'bg-red-400' },
  warn: { card: 'border-amber-400/40 bg-amber-400/[0.08]', icon: 'bg-amber-400' },
  info: { card: 'border-indigo-400/40 bg-indigo-400/[0.08]', icon: 'bg-indigo-400' },
};

const PublicTracking: React.FC = () => {
  const [serialNo, setSerialNo] = useState('');
  const [loading, setLoading] = useState(false);
  const [result, setResult] = useState<TrackingResponse | null>(null);
  const [error, setError] = useState('');

  const handleSearch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!serialNo.trim()) return;

    setLoading(true);
    setError('');
    setResult(null);

    try {
      const response = await api.get(`/public/tracking/${encodeURIComponent(serialNo.trim())}`);
      setResult(response.data);
    } catch (err) {
      setError(apiErrorMessage(err, 'Could not verify serial number. Please check your input.'));
    } finally {
      setLoading(false);
    }
  };

  const verdict = result ? verdictFor(result.authenticityStatus) : null;
  const hasDetails = !!result && result.batchNo != null;

  return (
    <div className="relative min-h-screen overflow-hidden bg-[#060a14] text-[#eef0f7]">
      <div className="bg-lab-grid absolute inset-0 opacity-70" aria-hidden="true" />
      {/* floating medicine shapes, seen through the glass */}
      <div className="float-1 absolute -left-6 top-48 h-48 w-20 overflow-hidden rounded-full" style={{ ['--r' as string]: '-28deg' }} aria-hidden="true">
        <div className="h-1/2 bg-[linear-gradient(90deg,#3730a3,#818cf8_50%,#4338ca)]" />
        <div className="h-1/2 bg-[linear-gradient(90deg,#b9bfd4,#ffffff_50%,#c9cee0)]" />
      </div>
      <div className="float-2 absolute right-[8%] top-[420px] h-24 w-24 rounded-full bg-[radial-gradient(circle_at_35%_30%,#99f6e4,#14b8a6_75%)]" aria-hidden="true" />

      <header className="relative mx-auto flex max-w-[1100px] flex-wrap items-center justify-between gap-4 p-6">
        <Link to="/"><Logo /></Link>
        <Link to="/login" className="glass rounded-xl px-4 py-2.5 text-sm font-semibold text-white">Staff sign in</Link>
      </header>

      <main className="relative mx-auto max-w-[760px] px-6 pb-20 pt-12 text-center">
        <motion.div initial={{ opacity: 0, y: 28 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.7, ease: [0.2, 0.7, 0.2, 1] }}>
          <h1 className="m-0 text-[clamp(34px,4.4vw,54px)] font-bold leading-[1.06] tracking-[-0.04em]">
            Is your medicine <span className="text-indigo-300">genuine?</span>
          </h1>
          <p className="mx-auto mt-[18px] max-w-[520px] text-[17px] leading-relaxed text-white/70">
            Enter the serial number printed on the pack. We check it against the manufacturer&apos;s records, recalls and expiry.
          </p>
        </motion.div>

        <form onSubmit={handleSearch} className="glass mt-9 flex flex-wrap gap-2.5 rounded-[20px] p-2.5 text-left">
          <label htmlFor="serial" className="sr-only">Serial number</label>
          <div className="relative min-w-0 flex-[1_1_320px]">
            <Search className="pointer-events-none absolute left-4 top-1/2 h-5 w-5 -translate-y-1/2 text-white/40" />
            <input
              id="serial"
              type="text"
              value={serialNo}
              onChange={(e) => setSerialNo(e.target.value)}
              placeholder="e.g. 550e8400-e29b-41d4-a716-446655440000"
              className="min-h-[52px] w-full rounded-[14px] border border-white/10 bg-black/20 pl-12 pr-4 font-mono-ui text-[15px] text-white placeholder:text-white/35 focus:border-indigo-400 focus:outline-none"
            />
          </div>
          <button
            type="submit"
            disabled={loading || !serialNo.trim()}
            className="min-h-[52px] rounded-[14px] bg-indigo-500 px-6 font-semibold text-white transition-colors hover:bg-indigo-400 disabled:opacity-50"
          >
            {loading ? 'Verifying...' : 'Verify'}
          </button>
        </form>

        {error && (
          <div className="mt-6 flex items-center gap-3 rounded-2xl border border-red-400/40 bg-red-400/10 p-4 text-left text-red-200" role="alert">
            <AlertTriangle className="h-5 w-5 shrink-0" />
            <p className="m-0">{error}</p>
          </div>
        )}

        {result && verdict && (
          <motion.div
            initial={{ opacity: 0, y: 16, scale: 0.98 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            transition={{ duration: 0.45, ease: [0.2, 0.8, 0.2, 1] }}
            className={`mt-8 rounded-[20px] border p-7 text-left backdrop-blur-xl ${TONES[verdict.tone].card}`}
            role="status"
          >
            <div className="flex flex-wrap items-center gap-4">
              <span className={`flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl text-[#060a14] ${TONES[verdict.tone].icon}`}>
                <verdict.Icon className="h-7 w-7" strokeWidth={2.4} />
              </span>
              <div className="min-w-0 flex-[1_1_260px]">
                <p className="m-0 text-[13px] text-white/65">Result</p>
                <p className="m-0 mt-1 font-display text-2xl font-bold tracking-[-0.02em]">{verdict.title}</p>
                <p className="m-0 mt-1.5 text-[15px] leading-normal text-white/75">{verdict.advice}</p>
              </div>
            </div>
            {hasDetails && (
              <dl className="mt-6 grid grid-cols-[repeat(auto-fit,minmax(150px,1fr))] gap-3">
                {[
                  ['Product', result.productName],
                  ['Batch', String(result.batchNo)],
                  ['Expiry', result.expDate],
                  ['QC result', result.qcStatus || 'Pending'],
                ].map(([label, value]) => (
                  <div key={label} className="rounded-xl bg-white/[0.05] p-3.5">
                    <dt className="text-xs text-white/60">{label}</dt>
                    <dd className="m-0 mt-1 font-semibold">{value}</dd>
                  </div>
                ))}
              </dl>
            )}
          </motion.div>
        )}

        <p className="mt-10 text-[13px] text-white/55">This check does not replace advice from your pharmacist or doctor.</p>
      </main>
    </div>
  );
};

export default PublicTracking;
