import React, { useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import {
  Activity,
  LogOut,
  ShieldCheck,
  Zap,
  Radio,
  Sparkles,
  Target,
  Trophy,
  MessagesSquare,
  Menu,
  X,
  LayoutGrid,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { api, extractErrorMessage } from '../lib/api';
import { WsMiniIndicator } from './StatusBadge';

const NAV_ITEMS = [
  { id: 'matches', label: 'Matches', to: '/matches', icon: LayoutGrid },
  { id: 'overview', label: 'Live Centre', tab: 'overview', icon: Activity },
  { id: 'ai', label: 'AI Match Centre', tab: 'ai', icon: Sparkles },
  { id: 'predictions', label: 'Predictions', tab: 'predictions', icon: Target },
  { id: 'leaderboard', label: 'Leaderboard', tab: 'leaderboard', icon: Trophy },
  { id: 'chat', label: 'Fan Chat', tab: 'chat', icon: MessagesSquare },
];

export function Navbar({
  matchId = 'demo',
  wsStatus,
  aiConfigured,
  onSimulated,
  activeTab,
  onSelectTab,
}) {
  const { user, isAuthenticated, isAdmin, logout, openAuthModal } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [simulating, setSimulating] = useState(false);
  const [simError, setSimError] = useState(null);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const isMatchesRoute = location.pathname === '/matches';

  const handleNavClick = (item) => {
    setMobileMenuOpen(false);
    if (item.to) {
      navigate(item.to);
      return;
    }
    if (item.tab) {
      if (onSelectTab && !isMatchesRoute) {
        onSelectTab(item.tab);
      } else {
        const base = matchId && matchId !== 'demo' ? `/matches/${matchId}` : '/';
        navigate(`${base}?tab=${item.tab}`);
      }
    }
  };

  const isItemActive = (item) => {
    if (item.to) return location.pathname === item.to;
    if (isMatchesRoute) return false;
    return (activeTab || 'overview') === item.tab;
  };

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
    <header className="sticky top-0 z-40 border-b border-navy-700/80 bg-navy-950/90 backdrop-blur-xl">
      <div className="mx-auto flex h-16 max-w-[1440px] items-center justify-between gap-3 px-4 sm:px-6">
        {/* Brand */}
        <div className="flex items-center gap-5 min-w-0">
          <Link to="/" className="flex items-center gap-2.5 shrink-0 group">
            <div className="relative flex h-9 w-9 items-center justify-center rounded-lg bg-live text-navy-950 shadow-md shadow-live/15 transition-transform group-hover:scale-105">
              <Radio className="h-5 w-5" strokeWidth={2.5} />
            </div>
            <div className="leading-none">
              <span className="font-display text-base sm:text-lg font-bold tracking-tight text-white">
                KRIKBUZZ <span className="text-live">LIVE</span>
              </span>
              <p className="text-[9px] font-semibold uppercase tracking-[0.2em] text-slate-400">
                Broadcast Centre
              </p>
            </div>
          </Link>

          {/* Desktop Navigation */}
          <nav aria-label="Main navigation" className="hidden lg:flex items-center gap-1">
            {NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const active = isItemActive(item);
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => handleNavClick(item)}
                  className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    active
                      ? 'bg-navy-800 text-white border border-navy-700 shadow-sm'
                      : 'text-slate-400 hover:text-white hover:bg-navy-800/50 border border-transparent'
                  }`}
                >
                  <Icon
                    className={`h-3.5 w-3.5 ${
                      active
                        ? item.id === 'ai'
                          ? 'text-cyan-400'
                          : 'text-live'
                        : 'text-slate-500'
                    }`}
                  />
                  {item.label}
                </button>
              );
            })}
          </nav>
        </div>

        {/* Right Controls */}
        <div className="flex items-center gap-2 sm:gap-2.5 shrink-0">
          {wsStatus && <WsMiniIndicator wsStatus={wsStatus} />}

          {typeof aiConfigured === 'boolean' && (
            <span
              title={
                aiConfigured
                  ? 'Groq LLM active'
                  : 'SQL Stat Engine active (Groq fallback)'
              }
              className={`hidden md:inline-flex items-center gap-1 rounded-md border px-2 py-1 text-[11px] font-semibold ${
                aiConfigured
                  ? 'border-cyan-400/30 bg-cyan-400/10 text-cyan-400'
                  : 'border-navy-700 bg-navy-850 text-slate-400'
              }`}
            >
              <Sparkles className="h-3 w-3" />
              {aiConfigured ? 'Groq AI' : 'Stat Engine'}
            </span>
          )}

          {isAdmin && (
            <button
              onClick={handleSimulate}
              disabled={simulating}
              className="inline-flex items-center gap-1.5 rounded-lg bg-amber-500/15 px-3 py-1.5 text-xs font-semibold text-amber-300 border border-amber-500/35 hover:bg-amber-500/25 transition disabled:opacity-50"
            >
              <Zap className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">{simulating ? 'Bowling...' : 'Bowl Ball'}</span>
            </button>
          )}

          {isAuthenticated ? (
            <div className="flex items-center gap-2">
              <div className="hidden sm:flex items-center gap-2 rounded-lg border border-navy-700 bg-navy-850 px-2.5 py-1.5">
                <div className="flex h-6 w-6 items-center justify-center rounded-md bg-live/15 text-[11px] font-bold text-live">
                  {user.name?.charAt(0).toUpperCase() || 'F'}
                </div>
                <div className="leading-tight">
                  <p className="text-xs font-semibold text-slate-100 max-w-[100px] truncate">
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
                className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-navy-700 bg-navy-850 text-slate-300 hover:border-red-500/40 hover:text-red-300 transition"
              >
                <LogOut className="h-4 w-4" />
              </button>
            </div>
          ) : (
            <div className="hidden sm:flex items-center gap-2">
              <button
                onClick={() => openAuthModal('login')}
                className="rounded-lg border border-navy-700 bg-navy-850 px-3.5 py-1.5 text-xs font-semibold text-slate-200 hover:border-navy-600 hover:text-white transition"
              >
                Log in
              </button>
              <button
                onClick={() => openAuthModal('signup')}
                className="rounded-lg bg-live px-3.5 py-1.5 text-xs font-bold text-navy-950 hover:bg-live-dim transition shadow-sm shadow-live/15"
              >
                Sign up
              </button>
            </div>
          )}

          {/* Mobile Menu Toggle */}
          <button
            type="button"
            onClick={() => setMobileMenuOpen((v) => !v)}
            aria-label={mobileMenuOpen ? 'Close navigation menu' : 'Open navigation menu'}
            aria-expanded={mobileMenuOpen}
            className="inline-flex lg:hidden h-9 w-9 items-center justify-center rounded-lg border border-navy-700 bg-navy-850 text-slate-200 hover:text-white transition"
          >
            {mobileMenuOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
          </button>
        </div>
      </div>

      {/* Mobile Navigation Drawer */}
      {mobileMenuOpen && (
        <div className="lg:hidden border-t border-navy-700/80 bg-navy-900/95 backdrop-blur-xl px-4 py-3 space-y-3 animate-ball-in">
          <nav aria-label="Mobile navigation" className="grid grid-cols-2 gap-2">
            {NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const active = isItemActive(item);
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => handleNavClick(item)}
                  className={`flex items-center gap-1.5 rounded-lg px-2.5 py-2.5 text-[11px] font-semibold text-left transition min-h-[44px] ${
                    active
                      ? 'bg-navy-800 text-white border border-live/40'
                      : 'bg-navy-850/80 text-slate-300 border border-navy-700/70 hover:text-white'
                  }`}
                >
                  <Icon
                    className={`h-3.5 w-3.5 shrink-0 ${
                      active ? 'text-live' : 'text-slate-400'
                    }`}
                  />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>

          {!isAuthenticated && (
            <div className="grid grid-cols-2 gap-2 pt-2 border-t border-navy-700/70 sm:hidden">
              <button
                onClick={() => {
                  setMobileMenuOpen(false);
                  openAuthModal('login');
                }}
                className="rounded-lg border border-navy-700 bg-navy-850 py-2.5 text-xs font-semibold text-slate-200"
              >
                Log in
              </button>
              <button
                onClick={() => {
                  setMobileMenuOpen(false);
                  openAuthModal('signup');
                }}
                className="rounded-lg bg-live py-2.5 text-xs font-bold text-navy-950"
              >
                Sign up
              </button>
            </div>
          )}
        </div>
      )}

      {simError && (
        <div className="border-t border-red-500/30 bg-red-500/10 px-4 py-1.5 text-center text-xs text-red-300">
          {simError}
        </div>
      )}
    </header>
  );
}
