import React from 'react';
import { MessageSquareText, Sparkles, Radio } from 'lucide-react';
import { EmptyState } from './EmptyState';

function eventBadgeClass(label) {
  switch (label) {
    case '6':
      return 'bg-gold/20 text-amber-300 border-gold/50';
    case '4':
      return 'bg-sky-500/20 text-sky-300 border-sky-400/50';
    case 'W':
      return 'bg-red-500/25 text-red-300 border-red-500/60';
    case 'WD':
    case 'NB':
      return 'bg-purple-500/20 text-purple-300 border-purple-400/50';
    case '0':
      return 'bg-navy-800 text-slate-400 border-navy-700';
    default:
      return 'bg-live/15 text-live border-live/35';
  }
}

export function CommentaryFeed({ balls }) {
  return (
    <section className="panel-card flex flex-col overflow-hidden">
      <div className="flex items-center justify-between border-b border-navy-700/70 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <MessageSquareText className="h-4 w-4 text-live" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Ball-by-Ball Commentary
          </h2>
        </div>
        <span className="text-[11px] font-medium text-slate-400 tabular-nums">
          {balls.length} {balls.length === 1 ? 'delivery' : 'deliveries'}
        </span>
      </div>

      <div role="feed" aria-label="Ball-by-ball commentary" className="max-h-[460px] overflow-y-auto divide-y divide-navy-800/80">
        {balls.length === 0 ? (
          <div className="p-5">
            <EmptyState
              icon={Radio}
              title="Waiting for the next delivery"
              description="Live deliveries and AI commentary appear automatically every few seconds."
            />
          </div>
        ) : (
          balls.map((ball) => (
            <article
              key={ball.seq}
              className="flex gap-3 px-4 py-3.5 hover:bg-navy-800/35 transition animate-ball-in sm:px-5"
            >
              <div className="flex flex-col items-center gap-1 shrink-0 pt-0.5">
                <span className="text-[11px] font-semibold text-slate-400 tabular-nums">
                  {ball.overLabel}
                </span>
                <span
                  className={`inline-flex h-8 min-w-8 items-center justify-center rounded-full border px-2 text-xs font-bold tabular-nums ${eventBadgeClass(
                    ball.eventLabel
                  )}`}
                >
                  {ball.eventLabel}
                </span>
              </div>

              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-xs font-semibold text-slate-200">
                    {ball.bowlerName} <span className="font-normal text-slate-500">to</span>{' '}
                    {ball.batterName}
                  </p>
                  <div className="flex items-center gap-2">
                    <span className="text-[11px] font-medium text-slate-400 tabular-nums">
                      {ball.battingTeam} {ball.scoreRuns}/{ball.scoreWickets}
                    </span>
                    {ball.commentarySource === 'GROQ' && (
                      <span className="inline-flex items-center gap-0.5 rounded bg-sky-500/15 px-1.5 py-0.5 text-[9px] font-bold uppercase tracking-wider text-sky-300 border border-sky-400/30">
                        <Sparkles className="h-2.5 w-2.5" />
                        AI
                      </span>
                    )}
                  </div>
                </div>

                <p className="mt-1 text-xs leading-relaxed text-slate-300">
                  {ball.commentary ? (
                    ball.commentary
                  ) : (
                    <span className="italic text-slate-500">Generating commentary...</span>
                  )}
                </p>

                <div className="mt-1.5 flex items-center gap-2 text-[10px] text-slate-500 tabular-nums">
                  <span>Seq #{ball.seq}</span>
                  <span>•</span>
                  <span>{ball.totalRuns} run{ball.totalRuns === 1 ? '' : 's'}</span>
                  {ball.extraType && (
                    <>
                      <span>•</span>
                      <span className="text-purple-300">{ball.extraType}</span>
                    </>
                  )}
                  {ball.wicketType && (
                    <>
                      <span>•</span>
                      <span className="text-red-400 font-semibold">{ball.wicketType}</span>
                    </>
                  )}
                </div>
              </div>
            </article>
          ))
        )}
      </div>
    </section>
  );
}
