import React from 'react';
import { Outlet, Navigate, Link } from 'react-router-dom';
import { Check } from 'lucide-react';
import { motion } from 'framer-motion';
import { useAuth } from '../contexts/AuthContext';
import Logo from '../components/brand/Logo';

const ease = [0.2, 0.7, 0.2, 1] as const;

const AuthLayout: React.FC = () => {
  const { isAuthenticated } = useAuth();

  if (isAuthenticated) {
    return <Navigate to="/dashboard/inventory" replace />;
  }

  return (
    <div className="relative z-10 flex min-h-screen flex-wrap bg-[#060a14]">
      {/* Brand panel */}
      <div className="relative flex min-w-0 flex-[1_1_520px] flex-col justify-between gap-12 overflow-hidden border-r border-white/[0.06] bg-[#0a0f22] p-8 sm:p-12">
        <div className="bg-lab-grid absolute inset-0" aria-hidden="true" />
        {/* floating medicine shapes behind the glass */}
        <div className="float-1 absolute -right-6 top-24 h-56 w-24 overflow-hidden rounded-full opacity-90" style={{ ['--r' as string]: '28deg' }} aria-hidden="true">
          <div className="h-1/2 bg-[linear-gradient(90deg,#3730a3,#818cf8_50%,#4338ca)]" />
          <div className="h-1/2 bg-[linear-gradient(90deg,#b9bfd4,#ffffff_50%,#c9cee0)]" />
        </div>
        <div className="float-3 absolute bottom-28 left-10 h-20 w-20 rounded-full bg-[radial-gradient(circle_at_35%_30%,#99f6e4,#14b8a6_75%)]" aria-hidden="true" />

        <Link to="/" className="relative w-fit"><Logo /></Link>

        <motion.div
          initial={{ opacity: 0, y: 28 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.7, ease }}
          className="glass relative max-w-[480px] rounded-3xl p-8"
        >
          <h1 className="m-0 text-[clamp(30px,3.4vw,44px)] font-bold leading-[1.08] tracking-[-0.04em]">
            Quality decisions you can <span className="text-indigo-300">defend in an audit.</span>
          </h1>
          <p className="mt-5 text-[17px] leading-relaxed text-white/70">
            Every action you take here is signed with your account and written to the hash-chained ledger.
          </p>
        </motion.div>

        <div className="relative flex flex-wrap gap-6 text-[13px] text-white/65">
          <span className="flex items-center gap-2"><Check className="h-4 w-4 text-emerald-400" strokeWidth={2.2} />21 CFR Part 11 e-signatures</span>
          <span className="flex items-center gap-2"><Check className="h-4 w-4 text-emerald-400" strokeWidth={2.2} />Role-based access</span>
        </div>
      </div>

      {/* Form */}
      <div className="flex min-w-0 flex-[1_1_420px] items-center justify-center px-6 py-12">
        <motion.div
          initial={{ opacity: 0, y: 28 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.7, delay: 0.12, ease }}
          className="w-full max-w-[400px]"
        >
          <Outlet />
        </motion.div>
      </div>
    </div>
  );
};

export default AuthLayout;
