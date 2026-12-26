import React, { useCallback, useEffect, useState } from 'react';
import { Target, Lock, CheckCircle2, AlertCircle, Sparkles } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { useAuth } from '../context/AuthContext';

const BUCKETS = [
  { id: '0-5', label: '0–5', desc: 'Tight over' },
  { id: '6-10', label: '6–10', desc: 'Balanced' },
  { id: '11+', label: '11+', desc: 'Big over' },
];

export function PredictionPanel({ matchId, match, scoredBanner, onNotify }) {
  const { isAuthenticated, openAuthModal } = useAuth();
  const [myPredictions, setMyPredictions] = useState([]);
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState(null);

  const nextOver = match ? match.nextPredictableOver : null;
  const isFinalOver = match ? match.currentOverNumber >= match.oversLimit : false;

  const loadMyPredictions = useCallback(async () => {
    if (!isAuthenticated) {
      setMyPredictions([]);
      return;
    }
    try {
      const { data } = await api.get(`/api/matches/${matchId}/predictions/me`);
      setMyPredictions(data || []);
    } catch {
      // Keep previous predictions on transient error
    }
  }, [matchId, isAuthenticated]);

  useEffect(() => {
    loadMyPredictions();
  }, [loadMyPredictions, scoredBanner?.at]);

  const activePrediction = match
    ? myPredictions.find(
        (p) =>
          p.cycle === match.cycle &&
          p.innings === match.innings &&
          p.overNumber === nextOver
      )
    : null;

  const handlePredict = async (bucket) => {
    if (!isAuthenticated) {
      openAuthModal('login');
      return;
    }
    if (!nextOver || isFinalOver) return;

    setSubmitting(true);
    setFeedback(null);
    try {
      const { data } = await api.post(`/api/matches/${matchId}/predictions`, {
        overNumber: nextOver,
        bucket,
      });
      setMyPredictions((prev) => [data, ...prev]);
      const msg = `Locked in ${bucket} runs for Over ${nextOver}!`;
      setFeedback({ type: 'success', text: msg });
      if (onNotify) onNotify('success', msg);
    } catch (err) {
      const msg = extractErrorMessage(err, 'Could not submit prediction.');
      setFeedback({ type: 'error', text: msg });
      if (onNotify) onNotify('error', msg);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <section className="panel-card overflow-hidden">
      <div className="flex items-center justify-between border-b border-navy-700/80 bg-navy-900/60 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <Target className="h-4 w-4 text-gold" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Next Over Prediction
          </h2>
        </div>
        {nextOver && !isFinalOver ? (
          <span className="rounded-md bg-live/15 border border-live/35 px-2.5 py-0.5 font-mono text-[11px] font-bold text-live tabular-nums">
            Over {nextOver} Open
          </span>
        ) : (
          <span className="inline-flex items-center gap-1 rounded-md bg-navy-800 border border-navy-700 px-2.5 py-0.5 text-[11px] font-semibold text-slate-400">
            <Lock className="h-3 w-3" /> Locked
          </span>
        )}
      </div>

      <div className="p-4 sm:p-5 space-y-4">
        {scoredBanner && (
          <div className="flex items-center gap-2 rounded-lg border border-live/35 bg-live/10 px-3 py-2 text-xs text-live animate-ball-in">
            <Sparkles className="h-4 w-4 shrink-0" />
            <span>
              Over <strong className="tabular-nums">{scoredBanner.over}</strong> scored:{' '}
              <strong className="tabular-nums">{scoredBanner.runs}</strong> runs ({scoredBanner.bucket})
            </span>
          </div>
        )}

        <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
          <span>
            Predict runs for <strong className="text-white">Over {nextOver || '—'}</strong>
          </span>
          <span className="text-[11px]">
            <strong className="text-live">Exact +10</strong> •{' '}
            <strong className="text-cyan-400">Adj +3</strong>
          </span>
        </div>

        <div className="grid grid-cols-3 gap-2.5">
          {BUCKETS.map((b) => {
            const isSelected = activePrediction?.bucket === b.id;
            const disabled = submitting || Boolean(activePrediction) || isFinalOver;
            return (
              <button
                key={b.id}
                type="button"
                onClick={() => handlePredict(b.id)}
                disabled={disabled}
                aria-pressed={isSelected}
                aria-label={`Predict ${b.label} runs for Over ${nextOver || ''}`}
                className={`group relative rounded-xl border p-3 text-center transition active:scale-[0.98] ${
                  isSelected
                    ? 'border-live bg-live/15 text-live shadow-md shadow-live/10'
                    : disabled
                    ? 'border-navy-700/60 bg-navy-900/50 text-slate-500 cursor-not-allowed'
                    : 'border-navy-700 bg-navy-900/80 text-white hover:border-live/60 hover:bg-navy-800'
                }`}
              >
                <p className="font-display text-lg font-bold tabular-nums">{b.label}</p>
                <p className="text-[10px] text-slate-400 mt-0.5">{b.desc}</p>
                {isSelected && (
                  <CheckCircle2 className="absolute right-1.5 top-1.5 h-3.5 w-3.5 text-live" />
                )}
              </button>
            );
          })}
        </div>

        {!isAuthenticated && (
          <button
            type="button"
            onClick={() => openAuthModal('login')}
            className="w-full rounded-lg border border-live/35 bg-live/10 px-3 py-2.5 text-xs font-semibold text-live hover:bg-live/20 transition"
          >
            Log in or Sign up to submit predictions
          </button>
        )}

        {activePrediction && (
          <div className="flex items-center justify-between rounded-lg border border-live/25 bg-live/[0.06] px-3 py-2 text-xs">
            <span className="text-slate-200">
              Locked pick for <strong className="text-white tabular-nums">Over {activePrediction.overNumber}</strong>
            </span>
            <span className="rounded bg-live/20 px-2 py-0.5 font-mono font-bold text-live tabular-nums">
              {activePrediction.bucket}
            </span>
          </div>
        )}

        {feedback && (
          <div
            role={feedback.type === 'error' ? 'alert' : 'status'}
            className={`flex items-start gap-2 rounded-lg border px-3 py-2 text-xs ${
              feedback.type === 'success'
                ? 'border-live/30 bg-live/10 text-live'
                : 'border-red-500/35 bg-red-500/10 text-red-300'
            }`}
          >
            {feedback.type === 'success' ? (
              <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
            ) : (
              <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
            )}
            <span>{feedback.text}</span>
          </div>
        )}

        {myPredictions.length > 0 && (
          <div className="border-t border-navy-700/70 pt-3">
            <p className="mb-2 text-[10px] font-bold uppercase tracking-wider text-slate-400">
              Your Recent Picks
            </p>
            <div className="space-y-1.5 max-h-36 overflow-y-auto pr-1">
              {myPredictions.slice(0, 6).map((p) => (
                <div
                  key={p.id}
                  className="flex items-center justify-between rounded-lg bg-navy-900/70 border border-navy-800 px-2.5 py-1.5 text-[11px]"
                >
                  <span className="text-slate-300 tabular-nums">
                    Inn {p.innings} • Ov {p.overNumber} →{' '}
                    <strong className="text-white font-mono">{p.bucket}</strong>
                  </span>
                  {p.scored ? (
                    <span
                      className={`font-bold tabular-nums ${
                        p.points === 10
                          ? 'text-live'
                          : p.points === 3
                          ? 'text-cyan-400'
                          : 'text-slate-500'
                      }`}
                    >
                      +{p.points} pts ({p.actualRuns}r)
                    </span>
                  ) : (
                    <span className="text-amber-400 font-medium">Pending</span>
                  )}
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
