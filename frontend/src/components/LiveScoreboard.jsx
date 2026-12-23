import React, { useEffect, useState } from 'react';
import { MapPin, Flame, Shield, TrendingUp } from 'lucide-react';
import { StatusBadge } from './StatusBadge';

const BALL_DESC = {
  '0': 'Dot ball, no run',
  '1': '1 run',
  '2': '2 runs',
  '3': '3 runs',
  '4': 'Four runs',
  '6': 'Six runs',
  'W': 'Wicket',
  'WD': 'Wide ball',
  'NB': 'No ball',
};

function BallPill({ label }) {
  const styles = {
    '6': 'bg-gold/20 text-amber-300 border-gold/50 shadow-[0_0_10px_rgba(245,158,11,0.2)]',
    '4': 'bg-sky-500/20 text-sky-300 border-sky-400/50',
    'W': 'bg-red-500/25 text-red-300 border-red-500/60',
    'WD': 'bg-purple-500/20 text-purple-300 border-purple-400/40',
    'NB': 'bg-purple-500/20 text-purple-300 border-purple-400/40',
    '0': 'bg-navy-800 text-slate-400 border-navy-700',
  };
  const cls = styles[label] || 'bg-live/15 text-live border-live/35';
  return (
    <span
      aria-label={BALL_DESC[label] || `Delivery ${label}`}
      className={`inline-flex h-8 min-w-8 items-center justify-center rounded-full border px-2 text-xs font-bold tabular-nums animate-ball-in ${cls}`}
    >
      {label}
    </span>
  );
}

export function LiveScoreboard({ matchDetail, wsStatus, lastBallFlash }) {
  const [flashing, setFlashing] = useState(false);

  useEffect(() => {
    if (!lastBallFlash) return;
    setFlashing(true);
    const t = setTimeout(() => setFlashing(false), 650);
    return () => clearTimeout(t);
  }, [lastBallFlash]);

  if (!matchDetail?.match) return null;
  const { match, striker, nonStriker, currentBowler, currentOverBalls = [] } = matchDetail;

  const isBattingA = match.battingTeam === match.teamAShort;
  const battingName = isBattingA ? match.teamAName : match.teamBName;
  const bowlingName = isBattingA ? match.teamBName : match.teamAName;
  const battingColor = isBattingA ? match.teamAColor : match.teamBColor;

  const requiredRate =
    match.targetRuns && match.innings === 2
      ? (() => {
          const runsNeeded = Math.max(0, match.targetRuns - match.runs);
          const ballsLeft = Math.max(0, match.oversLimit * 6 - match.legalBalls);
          return ballsLeft > 0 ? ((runsNeeded / ballsLeft) * 6).toFixed(2) : '0.00';
        })()
      : null;

  return (
    <section
      className={`panel-card overflow-hidden transition-colors duration-500 ${
        flashing ? 'ring-1 ring-live/50' : ''
      }`}
    >
      {/* Top Broadcast Bar */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-navy-700/70 bg-navy-900/80 px-4 py-3 sm:px-6">
        <div className="flex flex-wrap items-center gap-2.5">
          <StatusBadge wsStatus={wsStatus} matchStatus={match.status} />
          <span className="rounded-md bg-navy-800 px-2 py-0.5 text-[11px] font-semibold text-slate-300 border border-navy-700">
            {match.format} • INN {match.innings}
          </span>
          <span className="inline-flex items-center gap-1 text-xs text-slate-400">
            <MapPin className="h-3.5 w-3.5 text-slate-500" />
            {match.venue}
          </span>
        </div>
        <span className="text-[11px] font-medium text-slate-400 tabular-nums">
          Seq #{match.lastSeq} • Over {match.currentOverNumber}/{match.oversLimit}
        </span>
      </div>

      {/* Main Score Hero */}
      <div
        className={`relative px-4 py-5 sm:px-6 sm:py-6 ${flashing ? 'animate-score-flash' : ''}`}
      >
        <div className="flex flex-col gap-6 lg:flex-row lg:items-center lg:justify-between">
          {/* Teams + Primary Score */}
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-2.5">
              <div
                className="flex h-10 w-10 items-center justify-center rounded-xl font-display text-sm font-bold text-navy-950 shadow-lg"
                style={{ backgroundColor: battingColor || '#00E676' }}
              >
                {match.battingTeam}
              </div>
              <div>
                <h1 className="font-display text-lg font-bold text-white sm:text-xl leading-tight">
                  {battingName} <span className="text-slate-500 font-normal">vs</span> {bowlingName}
                </h1>
                <p className="text-xs font-medium text-live mt-0.5">
                  {match.resultText || `${match.battingTeam} batting`}
                </p>
              </div>
            </div>

            {match.firstInningsSummary && (
              <p className="inline-flex items-center gap-1.5 rounded-lg bg-navy-800/80 border border-navy-700/80 px-2.5 py-1 text-xs text-slate-300">
                <Shield className="h-3 w-3 text-sky-400" />
                1st Inn: <span className="font-semibold text-white tabular-nums">{match.firstInningsSummary}</span>
              </p>
            )}
          </div>

          {/* Big Scoreboard Digits */}
          <div className="flex flex-wrap items-end gap-6 sm:gap-8">
            <div aria-live="polite" aria-atomic="true">
              <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-slate-400">
                {match.battingTeam} Score
              </p>
              <div className="flex items-baseline gap-2.5 mt-0.5">
                <span className="font-display text-4xl font-bold tracking-tight text-white tabular-nums sm:text-5xl">
                  {match.runs}/{match.wickets}
                </span>
                <span className="font-display text-xl font-semibold text-live tabular-nums sm:text-2xl">
                  ({match.overs})
                </span>
              </div>
            </div>

            <div className="grid grid-cols-3 gap-4 border-l border-navy-700/70 pl-5 sm:gap-6 sm:pl-6">
              <div>
                <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">CRR</p>
                <p className="mt-0.5 font-display text-xl font-bold text-slate-100 tabular-nums">
                  {Number(match.runRate || 0).toFixed(2)}
                </p>
              </div>
              {requiredRate ? (
                <div>
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-amber-400">RRR</p>
                  <p className="mt-0.5 font-display text-xl font-bold text-amber-300 tabular-nums">
                    {requiredRate}
                  </p>
                </div>
              ) : (
                <div>
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">Extras</p>
                  <p className="mt-0.5 font-display text-xl font-bold text-slate-100 tabular-nums">
                    {match.extras}
                  </p>
                </div>
              )}
              <div>
                <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">P&apos;ship</p>
                <p className="mt-0.5 font-display text-xl font-bold text-sky-300 tabular-nums">
                  {match.partnershipRuns}
                  <span className="text-xs font-normal text-slate-400">({match.partnershipBalls})</span>
                </p>
              </div>
            </div>
          </div>
        </div>

        {/* Crease & Current Over Strip */}
        <div className="mt-5 grid grid-cols-1 gap-3 border-t border-navy-700/60 pt-4 md:grid-cols-3">
          {/* Active Batters */}
          <div className="rounded-xl bg-navy-900/70 border border-navy-700/60 p-3">
            <p className="mb-2 flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
              <Flame className="h-3 w-3 text-live" /> At the Crease
            </p>
            <div className="space-y-1.5">
              {[striker, nonStriker].filter(Boolean).map((batter, idx) => (
                <div key={batter.id} className="flex items-center justify-between text-xs">
                  <span className={`font-semibold truncate ${idx === 0 ? 'text-white' : 'text-slate-300'}`}>
                    {batter.name}
                    {idx === 0 && <span className="ml-1 text-live">*</span>}
                  </span>
                  <span className="tabular-nums text-slate-300 shrink-0 ml-2">
                    <span className="font-bold text-white">{batter.runsScored}</span>
                    <span className="text-slate-400"> ({batter.ballsFaced})</span>
                    <span className="ml-2 text-[10px] text-slate-500">
                      SR {Number(batter.strikeRate || 0).toFixed(0)}
                    </span>
                  </span>
                </div>
              ))}
              {!striker && !nonStriker && (
                <p className="text-xs text-slate-500">Waiting for first delivery...</p>
              )}
            </div>
          </div>

          {/* Current Bowler */}
          <div className="rounded-xl bg-navy-900/70 border border-navy-700/60 p-3">
            <p className="mb-2 flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
              <TrendingUp className="h-3 w-3 text-sky-400" /> Current Bowler
            </p>
            {currentBowler ? (
              <div className="flex items-center justify-between text-xs">
                <div>
                  <p className="font-semibold text-white">{currentBowler.name}</p>
                  <p className="text-[11px] text-slate-400 mt-0.5 tabular-nums">
                    Econ {Number(currentBowler.economy || 0).toFixed(2)} • WD {match.wides} • NB {match.noBalls}
                  </p>
                </div>
                <div className="text-right tabular-nums">
                  <p className="font-display text-lg font-bold text-white">
                    {currentBowler.wicketsTaken}-{currentBowler.runsConceded}
                  </p>
                  <p className="text-[11px] text-slate-400">{currentBowler.oversBowled} ov</p>
                </div>
              </div>
            ) : (
              <p className="text-xs text-slate-500">Waiting for bowler...</p>
            )}
          </div>

          {/* This Over */}
          <div className="rounded-xl bg-navy-900/70 border border-navy-700/60 p-3">
            <div className="mb-2 flex items-center justify-between">
              <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                This Over ({match.currentOverNumber})
              </p>
              <span className="text-[11px] font-semibold text-slate-300 tabular-nums">
                {currentOverBalls.reduce((sum, b) => sum + (b.totalRuns || 0), 0)} runs
              </span>
            </div>
            <div className="flex flex-wrap items-center gap-1.5 min-h-[32px]">
              {currentOverBalls.length > 0 ? (
                currentOverBalls.map((b) => <BallPill key={b.seq} label={b.eventLabel} />)
              ) : (
                <span className="text-xs text-slate-500">New over starting...</span>
              )}
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
