import React from 'react';
import { Trophy } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { EmptyState } from './EmptyState';

export function LeaderboardPanel({ leaderboard = [] }) {
  const { user } = useAuth();

  return (
    <section className="panel-card overflow-hidden">
      <div className="flex items-center justify-between border-b border-navy-700/70 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <Trophy className="h-4 w-4 text-gold" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Live Leaderboard
          </h2>
        </div>
        <span className="text-[11px] font-medium text-slate-400 tabular-nums">
          {leaderboard.length} ranked
        </span>
      </div>

      <div className="p-3 sm:p-4">
        {leaderboard.length === 0 ? (
          <EmptyState
            icon={Trophy}
            title="No scores yet"
            description="Submit a next-over prediction to claim the #1 spot when the over completes."
          />
        ) : (
          <div className="space-y-1.5 max-h-[260px] overflow-y-auto pr-1">
            {leaderboard.map((entry) => {
              const isMe = user && entry.userId === user.id;
              const rankStyle =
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
                  className={`flex items-center justify-between rounded-xl border px-3 py-2.5 text-xs transition ${
                    isMe
                      ? 'border-live/45 bg-live/10'
                      : 'border-navy-700/60 bg-navy-900/60 hover:bg-navy-800/60'
                  }`}
                >
                  <div className="flex items-center gap-2.5 min-w-0">
                    <span
                      className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full border text-[11px] font-bold tabular-nums ${rankStyle}`}
                    >
                      {entry.rank}
                    </span>
                    <div className="min-w-0">
                      <p className="font-semibold text-slate-100 truncate">
                        {entry.name}{' '}
                        {isMe && <span className="text-[10px] font-bold text-live">(You)</span>}
                      </p>
                      <p className="text-[10px] text-slate-400 tabular-nums">
                        {entry.exactHits} exact • {entry.adjacentHits} adj • {entry.accuracyPercent}% hit
                      </p>
                    </div>
                  </div>
                  <div className="text-right shrink-0 ml-2">
                    <p className="font-display text-base font-bold text-live tabular-nums">
                      {entry.totalPoints}
                    </p>
                    <p className="text-[9px] uppercase tracking-wider text-slate-500">pts</p>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
}
