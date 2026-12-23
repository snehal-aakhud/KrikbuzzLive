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
      <div className="flex items-center justify-between border-b border-navy-700/70 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <ClipboardList className="h-4 w-4 text-sky-400" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Live Scorecard
          </h2>
        </div>
        <div role="tablist" aria-label="Scorecard view" className="inline-flex rounded-lg bg-navy-900 p-0.5 border border-navy-700/70">
          {['batting', 'bowling'].map((t) => (
            <button
              key={t}
              role="tab"
              aria-selected={tab === t}
              onClick={() => setTab(t)}
              className={`rounded-md px-3 py-1 text-xs font-semibold capitalize transition ${
                tab === t
                  ? 'bg-navy-750 text-white shadow'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              {t === 'batting' ? `${match?.battingTeam || ''} Bat` : `${match?.bowlingTeam || ''} Bowl`}
            </button>
          ))}
        </div>
      </div>

      <div className="overflow-x-auto">
        {tab === 'batting' ? (
          battingCard.length === 0 ? (
            <div className="p-4">
              <EmptyState icon={ClipboardList} title="No batting records yet" />
            </div>
          ) : (
            <table className="w-full text-left text-xs">
              <thead className="border-b border-navy-700/60 bg-navy-900/50 text-[10px] uppercase tracking-wider text-slate-400">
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
                      className={`${isActive ? 'bg-live/5' : ''} ${played ? '' : 'opacity-45'}`}
                    >
                      <td className="px-4 py-2">
                        <div className="font-medium text-slate-100">
                          {p.name}
                          {p.id === matchDetail?.striker?.id && (
                            <span className="ml-1 text-live">*</span>
                          )}
                        </div>
                        <div className="text-[10px] text-slate-400">
                          {p.isOut ? p.dismissalText : isActive ? 'not out' : 'yet to bat'}
                        </div>
                      </td>
                      <td className="px-2 py-2 text-right font-bold text-white tabular-nums">
                        {p.runsScored}
                      </td>
                      <td className="px-2 py-2 text-right text-slate-300 tabular-nums">
                        {p.ballsFaced}
                      </td>
                      <td className="px-2 py-2 text-right text-slate-400 tabular-nums">
                        {p.fours}
                      </td>
                      <td className="px-2 py-2 text-right text-slate-400 tabular-nums">
                        {p.sixes}
                      </td>
                      <td className="px-4 py-2 text-right text-slate-300 tabular-nums">
                        {Number(p.strikeRate || 0).toFixed(1)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )
        ) : bowlingCard.length === 0 ? (
          <div className="p-4">
            <EmptyState icon={ClipboardList} title="No bowling figures yet" />
          </div>
        ) : (
          <table className="w-full text-left text-xs">
            <thead className="border-b border-navy-700/60 bg-navy-900/50 text-[10px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-4 py-2.5">Bowler</th>
                <th className="px-2 py-2.5 text-right">O</th>
                <th className="px-2 py-2.5 text-right">R</th>
                <th className="px-2 py-2.5 text-right">W</th>
                <th className="px-4 py-2.5 text-right">ECON</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-navy-800/80">
              {bowlingCard.map((p) => (
                <tr
                  key={p.id}
                  className={p.id === matchDetail?.currentBowler?.id ? 'bg-sky-500/5' : ''}
                >
                  <td className="px-4 py-2 font-medium text-slate-100">
                    {p.name}
                    {p.id === matchDetail?.currentBowler?.id && (
                      <span className="ml-1.5 text-[10px] font-semibold text-sky-400">BOWLING</span>
                    )}
                  </td>
                  <td className="px-2 py-2 text-right text-slate-300 tabular-nums">
                    {p.oversBowled}
                  </td>
                  <td className="px-2 py-2 text-right text-slate-300 tabular-nums">
                    {p.runsConceded}
                  </td>
                  <td className="px-2 py-2 text-right font-bold text-live tabular-nums">
                    {p.wicketsTaken}
                  </td>
                  <td className="px-4 py-2 text-right text-slate-300 tabular-nums">
                    {Number(p.economy || 0).toFixed(2)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  );
}
