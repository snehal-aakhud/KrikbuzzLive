import React, { useEffect, useState } from 'react';
import { X, Radio, AlertCircle, Eye, EyeOff } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage } from '../lib/api';

const PASSWORD_RULE = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{8,}$/;

export function AuthModal() {
  const { authModalMode, closeAuthModal, openAuthModal, login, signup } = useAuth();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    setError(null);
    setShowPassword(false);
  }, [authModalMode]);

  useEffect(() => {
    if (!authModalMode) return;
    const onKeyDown = (e) => {
      if (e.key === 'Escape') closeAuthModal();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [authModalMode, closeAuthModal]);

  if (!authModalMode) return null;
  const isSignup = authModalMode === 'signup';

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (isSignup) {
      if (name.trim().length < 2) {
        setError('Full name must be at least 2 characters.');
        return;
      }
      if (!PASSWORD_RULE.test(password)) {
        setError('Password must be 8+ characters with uppercase, lowercase, and a number.');
        return;
      }
    }
    setLoading(true);
    setError(null);
    try {
      if (isSignup) {
        await signup(name.trim(), email.trim(), password);
      } else {
        await login(email.trim(), password);
      }
      setName('');
      setEmail('');
      setPassword('');
      closeAuthModal();
    } catch (err) {
      setError(extractErrorMessage(err, isSignup ? 'Signup failed.' : 'Login failed.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-labelledby="auth-modal-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) closeAuthModal();
      }}
    >
      <div className="broadcast-surface relative w-full max-w-md p-6 animate-ball-in">
        <button
          onClick={closeAuthModal}
          aria-label="Close authentication modal"
          className="absolute right-4 top-4 rounded-lg p-1.5 text-slate-400 hover:bg-navy-800 hover:text-white transition"
        >
          <X className="h-5 w-5" aria-hidden="true" />
        </button>

        <div className="flex items-center gap-2.5 mb-5">
          <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-live text-navy-950">
            <Radio className="h-5 w-5" strokeWidth={2.5} aria-hidden="true" />
          </div>
          <div>
            <h2 id="auth-modal-title" className="font-display text-lg font-bold text-white">
              {isSignup ? 'Join KRIKBUZZ LIVE' : 'Welcome Back'}
            </h2>
            <p className="text-xs text-slate-400">
              {isSignup
                ? 'Create a FAN account for predictions & live chat'
                : 'Sign in to predict overs and chat live'}
            </p>
          </div>
        </div>

        <form onSubmit={handleSubmit} className="space-y-3.5" noValidate>
          {isSignup && (
            <div>
              <label htmlFor="auth-modal-name" className="block text-xs font-semibold text-slate-300 mb-1">
                Full Name
              </label>
              <input
                id="auth-modal-name"
                type="text"
                required
                minLength={2}
                autoComplete="name"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Aarav Sharma"
                className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none"
              />
            </div>
          )}

          <div>
            <label htmlFor="auth-modal-email" className="block text-xs font-semibold text-slate-300 mb-1">
              Email
            </label>
            <input
              id="auth-modal-email"
              type="email"
              required
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="fan@example.com"
              className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="auth-modal-password" className="block text-xs font-semibold text-slate-300 mb-1">
              Password
            </label>
            <div className="relative">
              <input
                id="auth-modal-password"
                type={showPassword ? 'text' : 'password'}
                required
                minLength={isSignup ? 8 : 1}
                autoComplete={isSignup ? 'new-password' : 'current-password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder={isSignup ? 'Min 8 chars (A-Z, a-z, 0-9)' : '••••••••'}
                className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 pr-10 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none"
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
            {isSignup && (
              <p className="mt-1 text-[10px] text-slate-400">
                Requires 8+ characters with uppercase, lowercase, and a number.
              </p>
            )}
          </div>

          {error && (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-xl border border-red-500/40 bg-red-500/10 px-3 py-2 text-xs text-red-300"
            >
              <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-xl bg-live py-2.5 text-sm font-bold text-navy-950 hover:bg-live-dim active:scale-[0.99] transition disabled:opacity-50"
          >
            {loading ? 'Please wait...' : isSignup ? 'Create Fan Account' : 'Log In'}
          </button>
        </form>

        <div className="mt-4 text-center text-xs text-slate-400">
          {isSignup ? 'Already have an account?' : 'New to KRIKBUZZ LIVE?'}{' '}
          <button
            onClick={() => openAuthModal(isSignup ? 'login' : 'signup')}
            className="font-semibold text-live hover:underline"
          >
            {isSignup ? 'Log in' : 'Sign up'}
          </button>
        </div>
      </div>
    </div>
  );
}
