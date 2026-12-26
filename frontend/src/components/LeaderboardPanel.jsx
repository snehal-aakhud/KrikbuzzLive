import React from 'react';
import { Trophy, Medal } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { EmptyState } from './EmptyState';

export function LeaderboardPanel({ leaderboard = [], expanded = false }) {
  const { user } = useAuth();
  const topThree = leaderboard.slice(0, 3);

  return (
    <section className="panel-card overflow-hidden">
      <div className="flex items-center justify-between border-b border-navy-700/80 bg-navy-900/60 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <Trophy className="h-4 w-4 text-gold" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Live Leaderboard
          </h2>
        </div>
        <span className="font-mono text-[11px] font-medium text-slate-400 tabular-nums">
          {leaderboard.length} ranked
        </span>
      </div>

      <div className="p-4 space-y-3">
        {leaderboard.length === 0 ? (
          <EmptyState
            icon={Trophy}
            title="No scores yet"
            description="Submit a next-over prediction to claim the #1 spot when the over completes."
          />
        ) : (
          <>
            {/* Top 3 Podium Cards */}
            {topThree.length > 0 && (
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                {topThree.map((entry) => {
                  const isMe = user && entry.userId === user.id;
                  const accent =
                    entry.rank === 1
                      ? 'border-gold/45 bg-gold/[0.08] text-amber-300'
                      : entry.rank === 2
                      ? 'border-slate-400/35 bg-slate-300/[0.06] text-slate-200'
                      : 'border-orange-400/35 bg-orange-500/[0.06] text-orange-300';

                  return (
                    <div
                      key={entry.userId}
                      className={`rounded-xl border p-3 flex sm:flex-col items-center sm:items-start justify-between gap-2 ${accent} ${
                        isMe ? 'ring-1 ring-live/60' : ''
                      }`}
                    >
                      <div className="flex items-center gap-2 min-w-0">
                        <span className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-md bg-navy-950/70 font-mono text-xs font-bold tabular-nums">
                          #{entry.rank}
                        </span>
                        <div className="min-w-0">
                          <p className="text-xs font-bold text-white truncate">
                            {entry.name}
                            {isMe && <span className="ml-1 text-[10px] text-live">(You)</span>}
                          </p>
                          <p className="text-[10px] text-slate-400 tabular-nums">
                            {entry.accuracyPercent}% hit
                          </p>
                        </div>
                      </div>
                      <div className="text-right sm:text-left sm:w-full sm:pt-1 sm:border-t sm:border-white/10">
                        <span className="font-display text-lg font-bold text-live tabular-nums">
                          {entry.totalPoints}
                        </span>
                        <span className="ml-1 text-[10px] uppercase tracking-wider text-slate-400">
                          pts
                        </span>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}

            {/* Full Ranking List */}
            <div
              className={`space-y-1.5 overflow-y-auto pr-1 ${
                expanded ? 'max-h-[460px]' : 'max-h-[220px]'
              }`}
            >
              {leaderboard.map((entry) => {
                const isMe = user && entry.userId === user.id;
                const rankBadge =
                  entry.rank === 1
                    ? 'bg-gold/20 text-amber-300 border-gold/40'
                    : entry.rank === 2
                    ? 'bg-slate-300/15 text-slate-200 border-slate-400/30'
                    : entry.rank === 3
                    ? 'bg-orange-500/15 text-orange-300 border-orange-400/30'
                    : 'bg-navy-800 text-slate-400 border-navy-700';

                return (
                  <div
                    key={entry.userId}
                    className={`flex items-center justify-between rounded-lg border px-3 py-2 text-xs transition ${
                      isMe
                        ? 'border-live/45 bg-live/10'
                        : 'border-navy-700/60 bg-navy-900/60 hover:bg-navy-800/60'
                    }`}
                  >
                    <div className="flex items-center gap-2.5 min-w-0">
                      <span
                        className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-md border font-mono text-[11px] font-bold tabular-nums ${rankBadge}`}
                      >
                        {entry.rank <= 3 ? <Medal className="h-3.5 w-3.5" /> : entry.rank}
                      </span>
                      <div className="min-w-0">
                        <p className="font-semibold text-slate-100 truncate">
                          {entry.name}{' '}
                          {isMe && <span className="text-[10px] font-bold text-live">(You)</span>}
                        </p>
                        <p className="text-[10px] text-slate-400 tabular-nums">
                          {entry.exactHits} exact • {entry.adjacentHits} adj •{' '}
                          {entry.accuracyPercent}% hit
                        </p>
                      </div>
                    </div>
                    <div className="text-right shrink-0 ml-2">
                      <p className="font-display text-sm font-bold text-live tabular-nums">
                        {entry.totalPoints}
                      </p>
                      <p className="text-[9px] uppercase tracking-wider text-slate-500">pts</p>
                    </div>
                  </div>
                );
              })}
            </div>
          </>
        )}
      </div>
    </section>
  );
}
