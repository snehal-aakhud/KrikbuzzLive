import React, { useEffect, useState } from 'react';
import { MapPin, Flame, Shield, TrendingUp, Target } from 'lucide-react';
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
    '6': 'bg-gold/20 text-amber-300 border-gold/50',
    '4': 'bg-cyan-400/15 text-cyan-400 border-cyan-400/45',
    'W': 'bg-red-500/20 text-red-300 border-red-500/55',
    'WD': 'bg-purple-500/20 text-purple-300 border-purple-400/40',
    'NB': 'bg-purple-500/20 text-purple-300 border-purple-400/40',
    '0': 'bg-navy-800 text-slate-400 border-navy-700',
  };
  const cls = styles[label] || 'bg-live/15 text-live border-live/35';
  return (
    <span
      aria-label={BALL_DESC[label] || `Delivery ${label}`}
      className={`inline-flex h-7 min-w-7 items-center justify-center rounded-md border px-1.5 font-mono text-xs font-bold tabular-nums animate-ball-in ${cls}`}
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
  const bowlingColor = isBattingA ? match.teamBColor : match.teamAColor;

  const isChasing = Boolean(match.targetRuns && match.innings === 2);
  const runsNeeded = isChasing ? Math.max(0, match.targetRuns - match.runs) : null;
  const ballsLeft = isChasing ? Math.max(0, match.oversLimit * 6 - match.legalBalls) : null;
  const requiredRate =
    isChasing && ballsLeft > 0 ? ((runsNeeded / ballsLeft) * 6).toFixed(2) : isChasing ? '0.00' : null;

  const overRuns = currentOverBalls.reduce((sum, b) => sum + (b.totalRuns || 0), 0);

  return (
    <section
      aria-label="Live Match Scoreboard"
      className={`broadcast-surface overflow-hidden transition-colors duration-300 ${
        flashing ? 'ring-1 ring-live/60' : ''
      }`}
    >
      {/* 1. Match Status Broadcast Bar */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-navy-700/80 bg-navy-950/70 px-4 py-2.5 sm:px-6">
        <div className="flex flex-wrap items-center gap-2.5">
          <StatusBadge wsStatus={wsStatus} matchStatus={match.status} />
          <span className="rounded-md bg-navy-800 px-2 py-0.5 text-[11px] font-semibold text-slate-200 border border-navy-700">
            {match.format} • INN {match.innings}
          </span>
          <span className="inline-flex items-center gap-1 text-xs text-slate-400">
            <MapPin className="h-3.5 w-3.5 text-cyan-400/80 shrink-0" />
            <span className="truncate max-w-[200px] sm:max-w-none">{match.venue}</span>
          </span>
        </div>
        <span className="font-mono text-[11px] font-medium text-slate-400 tabular-nums">
          Over {match.currentOverNumber}/{match.oversLimit} • #{match.lastSeq}
        </span>
      </div>

      {/* Main Hero Body */}
      <div className={`px-4 py-5 sm:px-6 sm:py-6 ${flashing ? 'animate-score-flash' : ''}`}>
        <div className="flex flex-col gap-6 lg:flex-row lg:items-center lg:justify-between">
          {/* 2. Team Names & Identity */}
          <div className="space-y-3 min-w-0">
            <div className="flex items-center gap-3">
              <div
                className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg font-display text-sm font-bold text-navy-950 shadow-md"
                style={{ backgroundColor: battingColor || '#A3FF12' }}
              >
                {match.battingTeam}
              </div>
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <h1 className="font-display text-lg font-bold text-white sm:text-2xl leading-tight tracking-tight">
                    {battingName}
                  </h1>
                  <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                    vs
                  </span>
                  <div className="inline-flex items-center gap-1.5">
                    <span
                      className="inline-block h-2.5 w-2.5 rounded-sm"
                      style={{ backgroundColor: bowlingColor || '#22D3EE' }}
                    />
                    <span className="font-display text-base font-semibold text-slate-300 sm:text-xl">
                      {bowlingName}
                    </span>
                  </div>
                </div>
                <p className="mt-1 text-xs font-semibold text-live">
                  {match.resultText || `${match.battingTeam} batting`}
                </p>
              </div>
            </div>

            {/* Context Chips: 1st Innings & Target */}
            <div className="flex flex-wrap items-center gap-2">
              {match.firstInningsSummary && (
                <span className="inline-flex items-center gap-1.5 rounded-md bg-navy-800/90 border border-navy-700 px-2.5 py-1 text-xs text-slate-300">
                  <Shield className="h-3.5 w-3.5 text-cyan-400" />
                  1st Inn:{' '}
                  <strong className="font-semibold text-white tabular-nums">
                    {match.firstInningsSummary}
                  </strong>
                </span>
              )}
              {isChasing && (
                <span className="inline-flex items-center gap-1.5 rounded-md bg-amber-500/10 border border-amber-500/30 px-2.5 py-1 text-xs text-amber-300 tabular-nums">
                  <Target className="h-3.5 w-3.5" />
                  Target <strong>{match.targetRuns}</strong> • Need{' '}
                  <strong>{runsNeeded}</strong> off <strong>{ballsLeft}</strong> balls
                </span>
              )}
            </div>
          </div>

          {/* 3. Score & 4. Overs & 5. Supporting Stats */}
          <div className="flex flex-col sm:flex-row sm:items-end gap-5 sm:gap-7">
            <div aria-live="polite" aria-atomic="true">
              <p className="text-[10px] font-bold uppercase tracking-[0.18em] text-slate-400">
                {match.battingTeam} • Innings {match.innings}
              </p>
              <div className="flex items-baseline gap-2.5 mt-0.5">
                <span className="font-display text-4xl font-bold tracking-tight text-white tabular-nums sm:text-5xl">
                  {match.runs}/{match.wickets}
                </span>
                <span className="font-display text-xl font-bold text-live tabular-nums sm:text-2xl">
                  ({match.overs})
                </span>
              </div>
            </div>

            <div className="grid grid-cols-3 gap-4 border-t border-navy-700/70 pt-3 sm:border-t-0 sm:border-l sm:pt-0 sm:pl-6 sm:gap-5">
              <div>
                <p className="text-[10px] font-bold uppercase tracking-wider text-slate-400">CRR</p>
                <p className="mt-0.5 font-display text-lg sm:text-xl font-bold text-white tabular-nums">
                  {Number(match.runRate || 0).toFixed(2)}
                </p>
              </div>
              {requiredRate ? (
                <div>
                  <p className="text-[10px] font-bold uppercase tracking-wider text-amber-400">RRR</p>
                  <p className="mt-0.5 font-display text-lg sm:text-xl font-bold text-amber-300 tabular-nums">
                    {requiredRate}
                  </p>
                </div>
              ) : (
                <div>
                  <p className="text-[10px] font-bold uppercase tracking-wider text-slate-400">Extras</p>
                  <p className="mt-0.5 font-display text-lg sm:text-xl font-bold text-white tabular-nums">
                    {match.extras}
                  </p>
                </div>
              )}
              <div>
                <p className="text-[10px] font-bold uppercase tracking-wider text-slate-400">P&apos;ship</p>
                <p className="mt-0.5 font-display text-lg sm:text-xl font-bold text-cyan-400 tabular-nums">
                  {match.partnershipRuns}
                  <span className="text-xs font-medium text-slate-400">
                    ({match.partnershipBalls})
                  </span>
                </p>
              </div>
            </div>
          </div>
        </div>

        {/* Crease, Bowler & This Over Strip */}
        <div className="mt-5 grid grid-cols-1 gap-3 border-t border-navy-700/70 pt-4 md:grid-cols-3">
          {/* Active Batters */}
          <div className="rounded-lg bg-navy-950/60 border border-navy-700/70 p-3">
            <p className="mb-2 flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wider text-slate-400">
              <Flame className="h-3.5 w-3.5 text-live" /> Batting Crease
            </p>
            <div className="space-y-1.5">
              {[striker, nonStriker].filter(Boolean).map((batter, idx) => (
                <div key={batter.id} className="flex items-center justify-between text-xs">
                  <span
                    className={`font-semibold truncate ${
                      idx === 0 ? 'text-white' : 'text-slate-300'
                    }`}
                  >
                    {batter.name}
                    {idx === 0 && <span className="ml-1 text-live font-bold">*</span>}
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
          <div className="rounded-lg bg-navy-950/60 border border-navy-700/70 p-3">
            <p className="mb-2 flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wider text-slate-400">
              <TrendingUp className="h-3.5 w-3.5 text-cyan-400" /> Current Bowler
            </p>
            {currentBowler ? (
              <div className="flex items-center justify-between text-xs">
                <div className="min-w-0">
                  <p className="font-semibold text-white truncate">{currentBowler.name}</p>
                  <p className="text-[11px] text-slate-400 mt-0.5 tabular-nums">
                    Econ {Number(currentBowler.economy || 0).toFixed(2)} • WD {match.wides} • NB{' '}
                    {match.noBalls}
                  </p>
                </div>
                <div className="text-right tabular-nums shrink-0 ml-2">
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

          {/* This Over / Last-Over Summary */}
          <div className="rounded-lg bg-navy-950/60 border border-navy-700/70 p-3">
            <div className="mb-2 flex items-center justify-between">
              <p className="text-[10px] font-bold uppercase tracking-wider text-slate-400">
                Over {match.currentOverNumber} Summary
              </p>
              <span className="font-mono text-[11px] font-semibold text-cyan-400 tabular-nums">
                {overRuns} {overRuns === 1 ? 'run' : 'runs'}
              </span>
            </div>
            <div className="flex flex-wrap items-center gap-1.5 min-h-[28px]">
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
