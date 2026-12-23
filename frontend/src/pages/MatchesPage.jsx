import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, MapPin, Activity, AlertTriangle } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { Navbar } from '../components/Navbar';
import { AuthModal } from '../components/AuthModal';
import { EmptyState } from '../components/EmptyState';

export function MatchesPage() {
  const [matches, setMatches] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    let active = true;
    api
      .get('/api/matches')
      .then((res) => {
        if (active) setMatches(res.data || []);
      })
      .catch((err) => {
        if (active) setError(extractErrorMessage(err, 'Failed to fetch matches.'));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  return (
    <div className="min-h-screen flex flex-col">
      <Navbar />
      <main className="mx-auto w-full max-w-[1200px] flex-1 px-4 py-6 sm:px-6 space-y-5">
        <div>
          <h1 className="font-display text-2xl font-bold text-white">Live &amp; Featured Matches</h1>
          <p className="text-sm text-slate-400 mt-1">
            Select a match to open the real-time scoreboard, AI commentary, predictions, and fan chat.
          </p>
        </div>

        {loading ? (
          <div className="h-40 rounded-2xl bg-navy-850 border border-navy-700/60 animate-pulse" />
        ) : error ? (
          <EmptyState icon={AlertTriangle} title="Could not load matches" description={error} />
        ) : matches.length === 0 ? (
          <EmptyState icon={Activity} title="No active matches" description="Check back shortly." />
        ) : (
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            {matches.map((m) => (
              <Link
                key={m.id}
                to={`/matches/${m.id}`}
                className="panel-card p-5 hover:border-live/50 transition group flex flex-col justify-between gap-4"
              >
                <div>
                  <div className="flex items-center justify-between gap-2 mb-3">
                    <span className="inline-flex items-center gap-1.5 rounded-full bg-live/15 px-2.5 py-0.5 text-[11px] font-bold text-live border border-live/30">
                      <span className="h-1.5 w-1.5 rounded-full bg-live animate-pulse-live" />
                      {m.status}
                    </span>
                    <span className="text-[11px] font-semibold text-slate-400">{m.format}</span>
                  </div>
                  <h2 className="font-display text-lg font-bold text-white group-hover:text-live transition">
                    {m.title}
                  </h2>
                  <p className="mt-1 inline-flex items-center gap-1 text-xs text-slate-400">
                    <MapPin className="h-3.5 w-3.5" /> {m.venue}
                  </p>
                </div>

                <div className="flex items-end justify-between border-t border-navy-700/60 pt-3">
                  <div>
                    <p className="text-[10px] uppercase tracking-wider text-slate-400">
                      {m.battingTeam} • Inn {m.innings}
                    </p>
                    <p className="font-display text-2xl font-bold text-white tabular-nums">
                      {m.runs}/{m.wickets}{' '}
                      <span className="text-base text-live">({m.overs})</span>
                    </p>
                  </div>
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-live">
                    Open Centre <ArrowRight className="h-4 w-4 group-hover:translate-x-0.5 transition" />
                  </span>
                </div>
              </Link>
            ))}
          </div>
        )}
      </main>
      <AuthModal />
    </div>
  );
}
