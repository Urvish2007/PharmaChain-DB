import React, { useState } from 'react';
import { useAuth } from '../contexts/AuthContext';
import api from '../api/client';
import { AuthResponse } from '../types';
import { GlassInput } from '../components/ui/GlassInput';
import { GlassButton } from '../components/ui/GlassButton';
import { User, Lock, AlertCircle } from 'lucide-react';
import { motion } from 'framer-motion';
import { Link } from 'react-router-dom';
import { apiErrorMessage, isNetworkError } from '../utils/apiError';

// Usernames seeded by db/02_security_schema.sql (passwords are in the README).
const DEMO_USERS = ['admin', 'qc.analyst', 'qa.manager', 'prod.supervisor', 'wh.manager', 'sales.rep', 'auditor'];

const Login: React.FC = () => {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const { login } = useAuth();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);

    try {
      const response = await api.post<AuthResponse>('/auth/login', {
        username,
        password,
      });
      login(response.data, username);
    } catch (err) {
      if (isNetworkError(err)) {
        setError('Network error: Cannot connect to the backend server. Is it running?');
      } else {
        setError(apiErrorMessage(err, 'Invalid credentials. Please try again.'));
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="w-full">
      <form className="space-y-6" onSubmit={handleSubmit}>
        <div>
          <h2 className="m-0 text-[28px] font-bold tracking-[-0.03em] text-white">Sign in</h2>
          <p className="mt-2 text-[15px] text-white/65">Use your plant account.</p>
        </div>

        {error && (
          <motion.div
            initial={{ opacity: 0, y: -8 }}
            animate={{ opacity: 1, y: 0 }}
            className="bg-red-500/8 border border-red-500/20 rounded-xl p-4 flex items-start gap-3"
          >
            <AlertCircle className="h-4 w-4 text-red-400 mt-0.5 shrink-0" strokeWidth={1.75} />
            <p className="text-sm text-red-300/80">{error}</p>
          </motion.div>
        )}

        <div className="space-y-5">
          <GlassInput
            id="username"
            name="username"
            type="text"
            label="Username"
            required
            placeholder="Enter your username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            icon={<User className="h-4 w-4" strokeWidth={1.75} />}
          />

          <GlassInput
            id="password"
            name="password"
            type="password"
            label="Password"
            required
            placeholder="••••••••"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            icon={<Lock className="h-4 w-4" strokeWidth={1.75} />}
          />
        </div>

        <div className="pt-1">
          <GlassButton
            type="submit"
            variant="primary"
            size="lg"
            isLoading={loading}
            className="w-full"
          >
            {loading ? 'Authenticating...' : 'Sign In'}
          </GlassButton>
        </div>

      </form>

      <div className="glass mt-6 rounded-2xl p-4">
        <p className="mb-2.5 text-xs font-semibold uppercase tracking-[0.12em] text-white/60">Demo roles</p>
        <div className="flex flex-wrap gap-2 font-mono-ui text-[13px]">
          {DEMO_USERS.map((u) => (
            <button
              key={u}
              type="button"
              onClick={() => setUsername(u)}
              className="rounded-lg bg-white/[0.06] px-2.5 py-1.5 text-white/85 transition-colors hover:bg-indigo-500/25 hover:text-white"
            >
              {u}
            </button>
          ))}
        </div>
      </div>

      <p className="mt-6 text-center text-sm">
        <Link to="/tracking" className="text-indigo-300 hover:text-indigo-200">Patient? Verify a medicine without signing in</Link>
      </p>
    </div>
  );
};

export default Login;
