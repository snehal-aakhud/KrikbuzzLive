import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Radio, AlertCircle, Eye, EyeOff, CheckCircle2 } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage } from '../lib/api';

const PASSWORD_RULE = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{8,}$/;

export function SignupPage() {
  const { signup } = useAuth();
  const navigate = useNavigate();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [success, setSuccess] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (name.trim().length < 2) {
      setError('Full name must be at least 2 characters.');
      return;
    }
    if (!PASSWORD_RULE.test(password)) {
      setError('Password must be 8+ characters with uppercase, lowercase, and a number.');
      return;
    }
    setLoading(true);
    setError(null);
    try {
      await signup(name.trim(), email.trim(), password);
      setSuccess(true);
      setTimeout(() => navigate('/'), 350);
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not create account.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center px-4 py-12">
      <div className="broadcast-surface w-full max-w-md p-6 sm:p-8">
        <Link to="/" className="flex items-center gap-2.5 mb-6 justify-center">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-live text-navy-950 shadow-md shadow-live/20">
            <Radio className="h-5 w-5" strokeWidth={2.5} />
          </div>
          <span className="font-display text-xl font-bold text-white">
            KRIKBUZZ <span className="text-live">LIVE</span>
          </span>
        </Link>

        <h1 className="font-display text-xl font-bold text-white text-center">
          Create your FAN account
        </h1>
        <p className="text-xs text-slate-400 text-center mt-1 mb-6">
          Public signups receive the FAN role automatically.
        </p>

        <form onSubmit={handleSubmit} className="space-y-4" noValidate>
          <div>
            <label htmlFor="signup-name" className="block text-xs font-semibold text-slate-300 mb-1.5">
              Full Name
            </label>
            <input
              id="signup-name"
              type="text"
              required
              minLength={2}
              autoComplete="name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Aarav Sharma"
              className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none transition"
            />
          </div>

          <div>
            <label htmlFor="signup-email" className="block text-xs font-semibold text-slate-300 mb-1.5">
              Email Address
            </label>
            <input
              id="signup-email"
              type="email"
              required
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="fan@example.com"
              className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none transition"
            />
          </div>

          <div>
            <label htmlFor="signup-password" className="block text-xs font-semibold text-slate-300 mb-1.5">
              Password
            </label>
            <div className="relative">
              <input
                id="signup-password"
                type={showPassword ? 'text' : 'password'}
                required
                minLength={8}
                autoComplete="new-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Min 8 chars (A-Z, a-z, 0-9)"
                className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 pr-10 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none transition"
              />
              <button
                type="button"
                onClick={() => setShowPassword((v) => !v)}
                aria-label={showPassword ? 'Hide password' : 'Show password'}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-md p-1 text-slate-400 hover:text-white transition"
              >
                {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
            <p className="mt-1.5 text-[11px] text-slate-400">
              Must include an uppercase letter, a lowercase letter, and a digit.
            </p>
          </div>

          {error && (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-xl border border-red-500/40 bg-red-500/10 px-3.5 py-2.5 text-xs text-red-300"
            >
              <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
              <span>{error}</span>
            </div>
          )}

          {success && (
            <div
              role="status"
              className="flex items-center gap-2 rounded-xl border border-live/40 bg-live/10 px-3.5 py-2.5 text-xs text-live"
            >
              <CheckCircle2 className="h-4 w-4 shrink-0" />
              <span>Account created! Entering Match Centre...</span>
            </div>
          )}

          <button
            type="submit"
            disabled={loading || success}
            className="w-full rounded-xl bg-live py-2.5 text-sm font-bold text-navy-950 hover:bg-live-dim active:scale-[0.99] transition disabled:opacity-50"
          >
            {loading ? 'Creating account...' : 'Sign Up'}
          </button>
        </form>

        <p className="mt-5 text-center text-xs text-slate-400">
          Already have an account?{' '}
          <Link to="/login" className="font-semibold text-live hover:underline">
            Log in
          </Link>
        </p>
      </div>
    </div>
  );
}
