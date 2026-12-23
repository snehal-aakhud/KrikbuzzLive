import React, { useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { Activity, LogOut, ShieldCheck, Zap, Radio, Sparkles } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { api, extractErrorMessage } from '../lib/api';
import { WsMiniIndicator } from './StatusBadge';

export function Navbar({ matchId = 'demo', wsStatus, aiConfigured, onSimulated }) {
  const { user, isAuthenticated, isAdmin, logout, openAuthModal } = useAuth();
  const location = useLocation();
  const [simulating, setSimulating] = useState(false);
  const [simError, setSimError] = useState(null);

  const handleSimulate = async () => {
    setSimulating(true);
    setSimError(null);
    try {
      await api.post(`/api/matches/${matchId}/simulate`, { count: 1 });
      if (onSimulated) onSimulated();
    } catch (err) {
      setSimError(extractErrorMessage(err, 'Simulate failed'));
      setTimeout(() => setSimError(null), 3500);
    } finally {
      setSimulating(false);
    }
  };

  return (
    <header className="sticky top-0 z-40 border-b border-navy-700/70 bg-navy-950/85 backdrop-blur-xl">
      <div className="mx-auto flex h-16 max-w-[1440px] items-center justify-between gap-3 px-4 sm:px-6">
        <div className="flex items-center gap-6">
          <Link to="/" className="flex items-center gap-2.5 group">
            <div className="relative flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-live to-emerald-600 shadow-lg shadow-live/20">
              <Radio className="h-5 w-5 text-navy-950" strokeWidth={2.5} />
              <span className="absolute -right-0.5 -top-0.5 h-2.5 w-2.5 rounded-full bg-live ring-2 ring-navy-950 animate-pulse-live" />
            </div>
            <div className="leading-none">
              <span className="font-display text-lg font-bold tracking-tight text-white">
                KRIKBUZZ <span className="text-live">LIVE</span>
              </span>
              <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-slate-400">
                AI Match Centre
              </p>
            </div>
          </Link>

          <nav aria-label="Main navigation" className="hidden md:flex items-center gap-1">
            <Link
              to="/"
              className={`rounded-lg px-3 py-1.5 text-sm font-medium transition ${
                location.pathname === '/' || location.pathname.startsWith('/matches/')
                  ? 'bg-navy-800 text-white'
                  : 'text-slate-400 hover:text-white hover:bg-navy-800/50'
              }`}
            >
              <span className="inline-flex items-center gap-1.5">
                <Activity className="h-3.5 w-3.5 text-live" />
                Live Centre
              </span>
            </Link>
            <Link
              to="/matches"
              className={`rounded-lg px-3 py-1.5 text-sm font-medium transition ${
                location.pathname === '/matches'
                  ? 'bg-navy-800 text-white'
                  : 'text-slate-400 hover:text-white hover:bg-navy-800/50'
              }`}
            >
              Matches
            </Link>
          </nav>
        </div>

        <div className="flex items-center gap-2.5 sm:gap-3">
          {wsStatus && <WsMiniIndicator wsStatus={wsStatus} />}

          <span
            title={aiConfigured ? 'Groq AI live' : 'Grounded DB fallback active (set GROQ_API_KEY for LLM)'}
            className={`hidden lg:inline-flex items-center gap-1 rounded-full border px-2.5 py-1 text-[11px] font-medium ${
              aiConfigured
                ? 'border-sky-400/30 bg-sky-400/10 text-sky-300'
                : 'border-navy-700 bg-navy-850 text-slate-400'
            }`}
          >
            <Sparkles className="h-3 w-3" />
            {aiConfigured ? 'Groq AI On' : 'AI Grounded'}
          </span>

          {isAdmin && (
            <button
              onClick={handleSimulate}
              disabled={simulating}
              className="inline-flex items-center gap-1.5 rounded-xl bg-amber-500/15 px-3 py-1.5 text-xs font-semibold text-amber-300 border border-amber-500/35 hover:bg-amber-500/25 transition disabled:opacity-50"
            >
              <Zap className="h-3.5 w-3.5" />
              {simulating ? 'Bowling...' : 'Bowl Ball'}
            </button>
          )}

          {isAuthenticated ? (
            <div className="flex items-center gap-2">
              <div className="hidden sm:flex items-center gap-2 rounded-xl border border-navy-700 bg-navy-850 px-3 py-1.5">
                <div className="flex h-6 w-6 items-center justify-center rounded-full bg-live/15 text-[11px] font-bold text-live">
                  {user.name?.charAt(0).toUpperCase() || 'F'}
                </div>
                <div className="leading-tight">
                  <p className="text-xs font-semibold text-slate-100 max-w-[110px] truncate">
                    {user.name}
                  </p>
                  <p className="text-[10px] font-medium text-slate-400 inline-flex items-center gap-0.5">
                    {isAdmin && <ShieldCheck className="h-2.5 w-2.5 text-amber-400" />}
                    {user.role}
                  </p>
                </div>
              </div>
              <button
                onClick={logout}
                title="Log out"
                aria-label="Log out"
                className="inline-flex h-9 w-9 items-center justify-center rounded-xl border border-navy-700 bg-navy-850 text-slate-300 hover:border-red-500/40 hover:text-red-300 transition"
              >
                <LogOut className="h-4 w-4" />
              </button>
            </div>
          ) : (
            <div className="flex items-center gap-2">
              <button
                onClick={() => openAuthModal('login')}
                className="rounded-xl border border-navy-700 bg-navy-850 px-3.5 py-1.5 text-xs font-semibold text-slate-200 hover:border-navy-600 hover:text-white transition"
              >
                Log in
              </button>
              <button
                onClick={() => openAuthModal('signup')}
                className="rounded-xl bg-live px-3.5 py-1.5 text-xs font-bold text-navy-950 hover:bg-live-dim transition shadow-md shadow-live/15"
              >
                Sign up
              </button>
            </div>
          )}
        </div>
      </div>
      {simError && (
        <div className="border-t border-red-500/30 bg-red-500/10 px-4 py-1.5 text-center text-xs text-red-300">
          {simError}
        </div>
      )}
    </header>
  );
}
