import React, { useEffect, useState } from 'react';
import { X, Radio, AlertCircle } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage } from '../lib/api';

export function AuthModal() {
  const { authModalMode, closeAuthModal, openAuthModal, login, signup } = useAuth();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    setError(null);
  }, [authModalMode]);

  if (!authModalMode) return null;
  const isSignup = authModalMode === 'signup';

  const handleSubmit = async (e) => {
    e.preventDefault();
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="panel-card relative w-full max-w-md p-6 animate-ball-in">
        <button
          onClick={closeAuthModal}
          className="absolute right-4 top-4 rounded-lg p-1 text-slate-400 hover:bg-navy-800 hover:text-white transition"
        >
          <X className="h-5 w-5" />
        </button>

        <div className="flex items-center gap-2.5 mb-5">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-live text-navy-950">
            <Radio className="h-5 w-5" strokeWidth={2.5} />
          </div>
          <div>
            <h2 className="font-display text-lg font-bold text-white">
              {isSignup ? 'Join KRIKBUZZ LIVE' : 'Welcome Back'}
            </h2>
            <p className="text-xs text-slate-400">
              {isSignup
                ? 'Create a FAN account for predictions & live chat'
                : 'Sign in to predict overs and chat live'}
            </p>
          </div>
        </div>

        <form onSubmit={handleSubmit} className="space-y-3.5">
          {isSignup && (
            <div>
              <label className="block text-xs font-medium text-slate-300 mb-1">Full Name</label>
              <input
                type="text"
                required
                minLength={2}
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Aarav Sharma"
                className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none"
              />
            </div>
          )}

          <div>
            <label className="block text-xs font-medium text-slate-300 mb-1">Email</label>
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="fan@example.com"
              className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-300 mb-1">Password</label>
            <input
              type="password"
              required
              minLength={isSignup ? 8 : 1}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder={isSignup ? 'Min 8 chars (A-Z, a-z, 0-9)' : '••••••••'}
              className="w-full rounded-xl border border-navy-700 bg-navy-950 px-3.5 py-2.5 text-sm text-white placeholder-slate-500 focus:border-live focus:outline-none"
            />
            {isSignup && (
              <p className="mt-1 text-[10px] text-slate-500">
                Requires 8+ characters with uppercase, lowercase, and a number.
              </p>
            )}
          </div>

          {error && (
            <div className="flex items-start gap-2 rounded-xl border border-red-500/40 bg-red-500/10 px-3 py-2 text-xs text-red-300">
              <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-xl bg-live py-2.5 text-sm font-bold text-navy-950 hover:bg-live-dim transition disabled:opacity-50"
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
