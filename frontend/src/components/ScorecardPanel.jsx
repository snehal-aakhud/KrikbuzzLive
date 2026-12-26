import React, { useState } from 'react';
import { ClipboardList } from 'lucide-react';
import { EmptyState } from './EmptyState';

export function ScorecardPanel({ matchDetail }) {
  const [tab, setTab] = useState('batting');
  const battingCard = matchDetail?.battingCard || [];
  const bowlingCard = matchDetail?.bowlingCard || [];
  const match = matchDetail?.match;

  return (
    <section className="panel-card overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-navy-700/80 bg-navy-900/60 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <ClipboardList className="h-4 w-4 text-cyan-400" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Live Scorecard
          </h2>
        </div>
        <div
          role="tablist"
          aria-label="Scorecard view"
          className="inline-flex rounded-lg bg-navy-950 p-0.5 border border-navy-700/80"
        >
          {['batting', 'bowling'].map((t) => (
            <button
              key={t}
              role="tab"
              aria-selected={tab === t}
              onClick={() => setTab(t)}
              className={`rounded-md px-3 py-1 text-xs font-semibold transition ${
                tab === t
                  ? 'bg-navy-800 text-live shadow-sm'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              {t === 'batting'
                ? `${match?.battingTeam || ''} Batting`
                : `${match?.bowlingTeam || ''} Bowling`}
            </button>
          ))}
        </div>
      </div>

      <div className="overflow-x-auto">
        {tab === 'batting' ? (
          battingCard.length === 0 ? (
            <div className="p-5">
              <EmptyState icon={ClipboardList} title="No batting records yet" />
            </div>
          ) : (
            <table className="w-full text-left text-xs">
              <thead className="border-b border-navy-700/70 bg-navy-900/50 text-[10px] font-bold uppercase tracking-wider text-slate-400">
                <tr>
                  <th className="px-4 py-2.5">Batter</th>
                  <th className="px-2 py-2.5 text-right">R</th>
                  <th className="px-2 py-2.5 text-right">B</th>
                  <th className="px-2 py-2.5 text-right">4s</th>
                  <th className="px-2 py-2.5 text-right">6s</th>
                  <th className="px-4 py-2.5 text-right">SR</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-navy-800/80">
                {battingCard.map((p) => {
                  const isActive =
                    p.id === matchDetail?.striker?.id || p.id === matchDetail?.nonStriker?.id;
                  const played = p.ballsFaced > 0 || p.isOut || isActive;
                  return (
                    <tr
                      key={p.id}
                      className={`transition-colors ${
                        isActive ? 'bg-live/[0.06]' : 'hover:bg-navy-800/30'
                      } ${played ? '' : 'opacity-45'}`}
                    >
                      <td className="px-4 py-2.5">
                        <div className="font-semibold text-slate-100">
                          {p.name}
                          {p.id === matchDetail?.striker?.id && (
                            <span className="ml-1 text-live font-bold">*</span>
                          )}
                        </div>
                        <div className="text-[10px] text-slate-400 mt-0.5">
                          {p.isOut ? p.dismissalText : isActive ? 'not out' : 'yet to bat'}
                        </div>
                      </td>
                      <td className="px-2 py-2.5 text-right font-bold text-white tabular-nums">
                        {p.runsScored}
                      </td>
                      <td className="px-2 py-2.5 text-right text-slate-300 tabular-nums">
                        {p.ballsFaced}
                      </td>
                      <td className="px-2 py-2.5 text-right text-slate-400 tabular-nums">
                        {p.fours}
                      </td>
                      <td className="px-2 py-2.5 text-right text-slate-400 tabular-nums">
                        {p.sixes}
                      </td>
                      <td className="px-4 py-2.5 text-right text-slate-300 tabular-nums font-mono">
                        {Number(p.strikeRate || 0).toFixed(1)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )
        ) : bowlingCard.length === 0 ? (
          <div className="p-5">
            <EmptyState icon={ClipboardList} title="No bowling figures yet" />
          </div>
        ) : (
          <table className="w-full text-left text-xs">
            <thead className="border-b border-navy-700/70 bg-navy-900/50 text-[10px] font-bold uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-4 py-2.5">Bowler</th>
                <th className="px-2 py-2.5 text-right">O</th>
                <th className="px-2 py-2.5 text-right">R</th>
                <th className="px-2 py-2.5 text-right">W</th>
                <th className="px-4 py-2.5 text-right">ECON</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-navy-800/80">
              {bowlingCard.map((p) => {
                const isBowling = p.id === matchDetail?.currentBowler?.id;
                return (
                  <tr
                    key={p.id}
                    className={`transition-colors ${
                      isBowling ? 'bg-cyan-400/[0.06]' : 'hover:bg-navy-800/30'
                    }`}
                  >
                    <td className="px-4 py-2.5 font-semibold text-slate-100">
                      {p.name}
                      {isBowling && (
                        <span className="ml-2 rounded bg-cyan-400/15 px-1.5 py-0.5 text-[9px] font-bold uppercase tracking-wider text-cyan-400">
                          Bowling
                        </span>
                      )}
                    </td>
                    <td className="px-2 py-2.5 text-right text-slate-300 tabular-nums font-mono">
                      {p.oversBowled}
                    </td>
                    <td className="px-2 py-2.5 text-right text-slate-300 tabular-nums">
                      {p.runsConceded}
                    </td>
                    <td className="px-2 py-2.5 text-right font-bold text-live tabular-nums">
                      {p.wicketsTaken}
                    </td>
                    <td className="px-4 py-2.5 text-right text-slate-300 tabular-nums font-mono">
                      {Number(p.economy || 0).toFixed(2)}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>
    </section>
  );
}
