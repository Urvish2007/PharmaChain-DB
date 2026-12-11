import React, { Suspense, lazy } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Check } from 'lucide-react';
import Logo from '../components/brand/Logo';

// three.js is heavy: load the 3D hero scene in its own chunk, after the text has painted.
const PillScene = lazy(() => import('../components/landing/PillScene'));

/* Real products from the demo seed data (db/01 + db/03_1000). */
const PRODUCTS = ['Parabufen', 'Omsergy', 'Exicof', 'Atorvastatin 20', 'Amoxyn', 'Vitarich', 'Zithrol 500', 'Aller-D', 'Cipro-Max', 'Ibupro-G', 'Glimeta 2', 'Para-500'];

const STEPS = [
  { tag: '01 · Dispense', title: 'Raw material leaves the warehouse', body: 'Stock drops the moment it is issued to a batch. Over-dispensing, or drawing from a rejected lot, is refused.' },
  { tag: '02 · Make', title: 'Only calibrated equipment runs', body: 'A production step on a machine past its calibration date never gets logged. The batch starts life Under Test.' },
  { tag: '03 · Test', title: 'The lab decides', body: 'A PASSED report moves the batch to QC-passed. FAILED rejects it on the spot. Change a result later and the audit log keeps who did it.' },
  { tag: '04 · Release', title: 'QA signs it out', body: 'Release needs a password re-entry: a Part 11 e-signature with a stated meaning. Until then, no sale goes through.' },
  { tag: '05 · Sell', title: 'Into the market, never past expiry', body: 'Sales stop at the expiry date and at the last unsold unit. A recall pulls the whole batch back in one transaction.' },
];

const STATS = [
  { value: '9', label: 'GMP rules enforced inside PostgreSQL, not just in the app' },
  { value: '7', label: 'roles, from QC analyst to read-only auditor' },
  { value: '1', label: 'call to recall a batch, quarantine stock and flag every serial' },
  { value: '0', label: 'edits possible to the audit ledger once written' },
];

/* Blister pockets: 5 indigo, 4 white, 1 empty. Each pops in a little after the previous one. */
const BLISTER = Array.from({ length: 10 }, (_, i) => ({
  fill: i < 5 ? 'radial-gradient(circle at 35% 30%, #c7d2fe, #6366f1 75%)' : 'radial-gradient(circle at 35% 30%, #ffffff, #d6dae8 75%)',
  empty: i === 9,
  range: `entry ${i * 4}% cover ${22 + i * 3}%`,
}));

const CapsuleDecor: React.FC<{ className?: string; style?: React.CSSProperties; top: string; bottom?: string }> = ({ className, style, top, bottom = 'linear-gradient(90deg,#b9bfd4,#ffffff 50%,#c9cee0)' }) => (
  <div className={className} style={{ borderRadius: 999, overflow: 'hidden', display: 'flex', flexDirection: 'column', ...style }} aria-hidden="true">
    <div style={{ flex: 1, background: top }} />
    <div style={{ flex: 1, background: bottom }} />
  </div>
);

const SectionLabel: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <p className="reveal m-0 font-mono-ui text-xs uppercase tracking-[0.14em] text-indigo-300">{children}</p>
);

const Landing: React.FC = () => {
  return (
    <div className="min-h-screen overflow-x-hidden bg-[#060a14] text-[#eef0f7]">
      <div className="scroll-progress sticky top-0 z-40 h-0.5 bg-indigo-400" aria-hidden="true" />

      {/* ── Navigation ── */}
      <header className="glass sticky top-3 z-30 mx-3 mt-3 rounded-2xl md:mx-auto md:max-w-[1180px]">
        <div className="flex flex-wrap items-center justify-between gap-3 py-2.5 pl-4 pr-3">
          <a href="#top" className="no-underline"><Logo size="sm" /></a>
          <nav className="flex flex-wrap items-center gap-0.5 text-sm" aria-label="Main">
            <a href="#journey" className="px-3.5 py-2.5 text-white/80 hover:text-white">The journey</a>
            <a href="#pack" className="px-3.5 py-2.5 text-white/80 hover:text-white">Serial tracking</a>
            <a href="#coldchain" className="px-3.5 py-2.5 text-white/80 hover:text-white">Cold chain</a>
            <Link to="/tracking" className="px-3.5 py-2.5 text-white/80 hover:text-white">Verify a pack</Link>
            <Link to="/login" className="ml-1.5 rounded-xl bg-indigo-500 px-[18px] py-2.5 font-bold text-white hover:bg-indigo-400">Sign in</Link>
          </nav>
        </div>
      </header>

      {/* ── Hero ── */}
      <section id="top" className="relative -mt-[76px] bg-[#0a0f22] pt-[76px]">
        <div className="bg-lab-grid absolute inset-0" aria-hidden="true" />
        <div className="relative mx-auto flex max-w-[1240px] flex-wrap items-center gap-8 px-7 pb-24 pt-[72px]">
          <div className="relative z-[2] min-w-0 flex-[1_1_500px]">
            <p className="glass mb-7 inline-flex rounded-[10px] px-3.5 py-2 font-mono-ui text-xs uppercase tracking-[0.1em] text-indigo-200">
              GMP compliance · Rx manufacturing
            </p>
            <h1 className="m-0 text-[clamp(44px,5.6vw,78px)] font-bold leading-[1.02] tracking-[-0.045em]">
              Medicine you can trace, <span className="text-indigo-300">from powder to pharmacy.</span>
            </h1>
            <p className="mt-7 max-w-[520px] text-lg leading-relaxed text-white/75">
              PharmaChain keeps a plant&apos;s quality record honest: what was dispensed, what the lab found, who released it,
              where every pack went and what happened when something went wrong.
            </p>
            <div className="mt-9 flex flex-wrap gap-3">
              <Link to="/dashboard/inventory" className="inline-flex min-h-[52px] items-center gap-2.5 rounded-[14px] bg-indigo-500 px-[26px] font-bold text-white shadow-[0_14px_34px_rgba(99,102,241,0.4)] hover:bg-indigo-400">
                Open the dashboard <ArrowRight className="h-4 w-4" strokeWidth={2.2} />
              </Link>
              <Link to="/tracking" className="glass inline-flex min-h-[52px] items-center rounded-[14px] px-[26px] font-bold text-white">
                Verify a medicine
              </Link>
            </div>
          </div>

          <div className="relative h-[560px] min-w-0 flex-[1_1_520px]">
            <Suspense fallback={null}>
              <PillScene className="absolute inset-0" />
            </Suspense>
            <div className="glass float-1 absolute bottom-9 left-0 z-[3] w-[280px] rounded-[20px] p-[18px]">
              <div className="flex items-center justify-between">
                <span className="text-xs text-white/70">Batch 5001 · Parabufen</span>
                <span className="rounded-full bg-emerald-400/15 px-2 py-0.5 text-[11px] font-bold text-emerald-300">Released</span>
              </div>
              <div className="mt-3.5 flex gap-1.5">
                <span className="h-1.5 flex-1 rounded bg-amber-400" />
                <span className="h-1.5 flex-1 rounded bg-blue-400" />
                <span className="h-1.5 flex-1 rounded bg-emerald-400" />
              </div>
              <div className="mt-2 flex justify-between font-mono-ui text-[10px] text-white/65">
                <span>UT</span><span>QC passed</span><span>QA released</span>
              </div>
            </div>
            <div className="glass float-2 absolute right-[4%] top-[18px] z-[3] rounded-[14px] px-3.5 py-3 font-mono-ui text-xs">
              <span className="text-white/65">Reefer 03</span> <span className="font-semibold text-emerald-300">4.6 °C</span>
            </div>
            <div className="glass float-3 absolute bottom-[120px] right-0 z-[3] flex items-center gap-2 rounded-[14px] px-3.5 py-3 text-[13px] font-semibold">
              <Check className="h-4 w-4 text-emerald-300" strokeWidth={2.2} /> Ledger chain verified
            </div>
          </div>
        </div>
      </section>

      {/* ── Product ticker ── */}
      <div className="overflow-hidden border-y border-white/[0.07] py-[22px]" aria-label="Products in the demo plant">
        <div className="marquee flex w-max gap-14 whitespace-nowrap font-display text-[28px] font-semibold tracking-[-0.02em] text-white/40">
          {[...PRODUCTS, ...PRODUCTS].map((p, i) => <span key={i} aria-hidden={i >= PRODUCTS.length}>{p}</span>)}
        </div>
      </div>

      {/* ── Journey ── */}
      <section id="journey" className="relative overflow-hidden">
        <CapsuleDecor className="scroll-drift absolute left-[1%] top-[180px] h-[180px] w-[70px]" style={{ ['--r' as string]: '-30deg' }} top="linear-gradient(90deg,#3730a3,#818cf8 50%,#4338ca)" />
        <div className="scroll-drift absolute right-[6%] top-[900px] h-[120px] w-[120px] rounded-full" style={{ ['--r' as string]: '20deg', background: 'radial-gradient(circle at 35% 30%, #99f6e4, #14b8a6 75%)' }} aria-hidden="true" />
        <div className="scroll-drift absolute right-[18%] top-[140px] h-9 w-[90px] rounded-[18px]" style={{ ['--r' as string]: '50deg', background: 'linear-gradient(180deg,#fde68a,#f59e0b)' }} aria-hidden="true" />

        <div className="relative mx-auto max-w-[1240px] px-7 pb-[100px] pt-[120px]">
          <div className="flex flex-wrap items-end justify-between gap-6">
            <h2 className="reveal m-0 max-w-[680px] text-[clamp(34px,4.2vw,56px)] font-bold leading-[1.04] tracking-[-0.04em]">
              One batch. <span className="text-indigo-300">Five checkpoints.</span>
            </h2>
            <p className="reveal m-0 max-w-[360px] text-base leading-relaxed text-white/70">
              Each step leaves a signed record. Skip one and the next simply refuses to happen.
            </p>
          </div>

          <ol className="relative mt-16 flex list-none flex-col gap-5 p-0 pl-14">
            <span className="absolute bottom-6 left-[18px] top-6 w-0.5 bg-white/[0.08]" aria-hidden="true" />
            <span className="scroll-draw absolute bottom-6 left-[18px] top-6 w-0.5 bg-indigo-400" aria-hidden="true" />
            {STEPS.map((s, i) => (
              <li key={s.tag} className={`glass reveal relative flex flex-wrap items-baseline gap-x-10 gap-y-3 rounded-[20px] px-7 py-6 ${i === STEPS.length - 1 ? 'border-indigo-400/45' : ''}`}>
                <span className={`absolute -left-[47px] top-7 h-5 w-5 rounded-full border-2 border-indigo-400 ${i === STEPS.length - 1 ? 'bg-indigo-400' : 'bg-[#060a14]'}`} aria-hidden="true" />
                <p className="m-0 flex-[0_0_120px] font-mono-ui text-[13px] text-indigo-300">{s.tag}</p>
                <div className="min-w-0 flex-[1_1_400px]">
                  <h3 className="m-0 text-[22px] font-semibold">{s.title}</h3>
                  <p className="mt-2 text-[15px] leading-relaxed text-white/70">{s.body}</p>
                </div>
              </li>
            ))}
          </ol>
        </div>
      </section>

      {/* ── Serialisation / blister pack ── */}
      <section id="pack" className="relative overflow-hidden border-y border-white/[0.07] bg-[#0a0f22]">
        <CapsuleDecor className="scroll-drift absolute left-[46%] top-20 h-40 w-16" style={{ ['--r' as string]: '35deg' }} top="linear-gradient(90deg,#b45309,#fbbf24 50%,#d97706)" />
        <div className="relative mx-auto flex max-w-[1240px] flex-wrap items-center gap-16 px-7 py-[120px]">
          <div className="min-w-0 flex-[1_1_420px]">
            <SectionLabel>Serialisation</SectionLabel>
            <h2 className="reveal mt-4 text-[clamp(34px,4.2vw,56px)] font-bold leading-[1.04] tracking-[-0.04em]">
              Every strip carries <span className="text-indigo-300">its own identity.</span>
            </h2>
            <p className="reveal mt-6 max-w-[460px] text-[17px] leading-relaxed text-white/75">
              Each pack gets its own serial number. A patient types it in and sees, without signing in, whether it is
              authentic, recalled, expired or not yet released.
            </p>
            <Link to="/tracking" className="glass reveal mt-8 inline-flex min-h-12 items-center rounded-[14px] px-[22px] font-bold text-indigo-100">
              Try the public check
            </Link>
          </div>
          <div className="flex min-w-0 flex-[1_1_460px] justify-center" aria-hidden="true">
            <div className="glass float-2 w-full max-w-[460px] rounded-3xl p-7" style={{ ['--r' as string]: '-4deg' }}>
              <div className="grid grid-cols-5 gap-[18px]">
                {BLISTER.map((b, i) => (
                  <div key={i} className="flex aspect-square items-center justify-center rounded-full bg-white/[0.08] shadow-[inset_0_-6px_12px_rgba(0,0,0,0.3)]">
                    {!b.empty && <div className="scroll-pop h-[74%] w-[74%] rounded-full" style={{ background: b.fill, animationRange: b.range }} />}
                  </div>
                ))}
              </div>
              <div className="mt-[22px] flex items-center justify-between gap-3 border-t border-dashed border-white/20 pt-3.5 font-mono-ui text-[11px] text-white/80">
                <span>OMSERGY · BATCH 5002 · EXP 08/2027</span>
                <span className="font-semibold text-emerald-300">SN verified</span>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* ── Cold chain ── */}
      <section id="coldchain" className="relative overflow-hidden">
        <div className="scroll-drift absolute left-[2%] top-[30px] h-[110px] w-[110px] rounded-full" style={{ background: 'radial-gradient(circle at 35% 30%, #c7d2fe, #4f46e5 75%)' }} aria-hidden="true" />
        <div className="relative mx-auto flex max-w-[1240px] flex-wrap items-center gap-16 px-7 py-[120px]">
          <div className="glass reveal min-w-0 flex-[1_1_520px] rounded-3xl p-7" aria-hidden="true">
            <div className="flex flex-wrap justify-between gap-2 font-mono-ui text-xs text-white/70">
              <span>Reefer sensor · batch 5010</span><span className="text-red-300">9.4 °C · recall started</span>
            </div>
            <svg viewBox="0 0 520 220" className="mt-[18px] block h-auto w-full">
              <rect x="0" y="70" width="520" height="80" fill="rgba(99,102,241,0.16)" />
              <line x1="0" y1="70" x2="520" y2="70" stroke="rgba(165,180,252,0.5)" strokeDasharray="4 6" />
              <line x1="0" y1="150" x2="520" y2="150" stroke="rgba(165,180,252,0.5)" strokeDasharray="4 6" />
              <text x="6" y="64" fill="#a5b4fc" fontFamily="JetBrains Mono" fontSize="11">8 °C</text>
              <text x="6" y="166" fill="#a5b4fc" fontFamily="JetBrains Mono" fontSize="11">2 °C</text>
              <polyline fill="none" stroke="#eef0f7" strokeWidth="2.5" strokeLinejoin="round" points="0,118 40,112 80,121 120,109 160,115 200,104 240,111 280,98 320,90 350,62 380,34 400,30 420,58 450,96 490,108 520,112" />
              <circle cx="400" cy="30" r="7" fill="#f87171" />
            </svg>
          </div>
          <div className="min-w-0 flex-[1_1_380px]">
            <SectionLabel>Cold chain</SectionLabel>
            <h2 className="reveal mt-4 text-[clamp(34px,4.2vw,52px)] font-bold leading-[1.04] tracking-[-0.04em]">
              A warm truck <span className="text-indigo-300">can&apos;t hide.</span>
            </h2>
            <p className="reveal mt-6 max-w-[440px] text-[17px] leading-relaxed text-white/75">
              Temperature readings stream in from IoT sensors. Leave the 2–8 °C band and the batch is recalled
              automatically, with the reading kept as evidence.
            </p>
          </div>
        </div>
      </section>

      {/* ── Numbers ── */}
      <section className="mx-auto max-w-[1240px] px-7 pb-10">
        <div className="glass reveal grid grid-cols-[repeat(auto-fit,minmax(230px,1fr))] rounded-3xl">
          {STATS.map((s) => (
            <div key={s.value} className="px-7 py-9">
              <p className="m-0 font-display text-[56px] font-bold leading-none tracking-[-0.04em]">{s.value}</p>
              <p className="mt-2.5 text-[15px] leading-normal text-white/75">{s.label}</p>
            </div>
          ))}
        </div>
      </section>

      {/* ── Call to action ── */}
      <section className="relative mx-auto max-w-[1240px] overflow-hidden px-7 pb-[140px] pt-32">
        <CapsuleDecor className="float-1 absolute right-[7%] top-2 h-[150px] w-[60px]" style={{ ['--r' as string]: '32deg' }} top="linear-gradient(90deg,#3730a3,#818cf8 50%,#4338ca)" />
        <div className="float-3 absolute bottom-[36px] left-[10%] h-[70px] w-[70px] rounded-full" style={{ background: 'radial-gradient(circle at 35% 30%, #99f6e4, #14b8a6 75%)' }} aria-hidden="true" />
        <div className="glass reveal relative flex flex-wrap items-center justify-between gap-8 rounded-[32px] p-[clamp(40px,6vw,80px)]">
          <div className="max-w-[620px]">
            <h2 className="m-0 text-[clamp(32px,4vw,52px)] font-bold leading-[1.04] tracking-[-0.04em]">
              Walk a batch from powder <span className="text-indigo-300">to pharmacy.</span>
            </h2>
            <p className="mt-[18px] text-[17px] leading-relaxed text-white/80">
              Sign in with a demo role: dispense, test, release, sell, then try to break a rule.
            </p>
          </div>
          <div className="flex flex-wrap gap-3">
            <Link to="/login" className="inline-flex min-h-[52px] items-center rounded-[14px] bg-indigo-500 px-7 font-bold text-white hover:bg-indigo-400">Sign in</Link>
            <Link to="/tracking" className="inline-flex min-h-[52px] items-center rounded-[14px] border border-white/25 px-7 font-bold text-white hover:bg-white/5">Verify a pack</Link>
          </div>
        </div>
      </section>

      <footer className="border-t border-white/[0.07]">
        <div className="mx-auto flex max-w-[1240px] flex-wrap justify-between gap-3 px-7 py-8 text-[13px] text-white/60">
          <span>PharmaChain · Compliance</span>
          <span className="font-mono-ui">Spring Boot · PostgreSQL · React</span>
        </div>
      </footer>
    </div>
  );
};

export default Landing;
