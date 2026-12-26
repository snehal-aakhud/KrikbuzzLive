import React, { useEffect, useRef, useState } from 'react';
import {
  Sparkles,
  Send,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  Bot,
  User,
  Database,
} from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';

const SUGGESTED_QUESTIONS = [
  'Who is currently dominating the match?',
  'What is the required run rate?',
  'How many runs are needed to win?',
  'Analyse the current batting performance.',
  'What could be the key turning point?',
];

export function AskMatchPanel({ matchId, aiConfigured, compact = false }) {
  const [question, setQuestion] = useState('');
  const [asking, setAsking] = useState(false);
  const [pendingQuestion, setPendingQuestion] = useState(null);
  const [history, setHistory] = useState([]);
  const [error, setError] = useState(null);
  const [lastFailedQuestion, setLastFailedQuestion] = useState(null);
  const scrollRef = useRef(null);

  useEffect(() => {
    if (scrollRef.current) {
      scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
    }
  }, [history.length, asking]);

  const submitQuestion = async (rawQuestion) => {
    const q = rawQuestion.trim();
    if (!q || asking) return;

    setAsking(true);
    setPendingQuestion(q);
    setError(null);
    setLastFailedQuestion(null);

    try {
      const { data } = await api.post(`/api/matches/${matchId}/ask`, { question: q });
      setHistory((prev) => [...prev, data].slice(-12));
      setQuestion('');
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to reach AI Match Centre.'));
      setLastFailedQuestion(q);
    } finally {
      setAsking(false);
      setPendingQuestion(null);
    }
  };

  const latestResponse = history.length > 0 ? history[history.length - 1] : null;
  const badgeState = latestResponse
    ? !latestResponse.grounded
      ? {
          label: 'Unavailable',
          className: 'border-amber-400/35 bg-amber-400/10 text-amber-300',
          icon: AlertCircle,
        }
      : latestResponse.aiPowered
        ? {
            label: 'Groq + DB Grounded',
            className: 'border-cyan-400/35 bg-cyan-400/10 text-cyan-400',
            icon: Database,
          }
        : {
            label: 'SQL Stat Engine',
            className: 'border-emerald-400/35 bg-emerald-400/10 text-emerald-300',
            icon: Database,
          }
    : aiConfigured
      ? {
          label: 'Groq + DB Grounded',
          className: 'border-cyan-400/35 bg-cyan-400/10 text-cyan-400',
          icon: Database,
        }
      : {
          label: 'SQL Stat Engine',
          className: 'border-navy-700 bg-navy-800 text-slate-300',
          icon: Database,
        };
  const BadgeIcon = badgeState.icon;

  return (
    <section className="panel-card flex flex-col overflow-hidden">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-navy-700/80 bg-navy-900/60 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2.5">
          <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-cyan-400/15 border border-cyan-400/35 text-cyan-400">
            <Sparkles className="h-4 w-4" />
          </div>
          <div>
            <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
              AI Match Centre
            </h2>
            <p className="text-[10px] text-slate-400">
              Ask live tactical &amp; statistical questions grounded in match data
            </p>
          </div>
        </div>
        <span
          className={`inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-[10px] font-bold uppercase tracking-wider ${badgeState.className}`}
        >
          <BadgeIcon className="h-3 w-3" />
          {badgeState.label}
        </span>
      </div>

      <div className="p-4 sm:p-5 flex flex-col gap-4">
        {/* Suggested Cricket Questions */}
        <div>
          <p className="mb-2 text-[10px] font-bold uppercase tracking-wider text-slate-400">
            Suggested Questions
          </p>
          <div className="flex flex-wrap gap-1.5">
            {SUGGESTED_QUESTIONS.map((q) => (
              <button
                key={q}
                type="button"
                onClick={() => submitQuestion(q)}
                disabled={asking}
                className="rounded-lg border border-navy-700 bg-navy-900/80 px-2.5 py-1.5 text-[11px] font-medium text-slate-300 hover:border-cyan-400/50 hover:text-cyan-300 hover:bg-navy-800 transition disabled:opacity-50 text-left"
              >
                {q}
              </button>
            ))}
          </div>
        </div>

        {/* Conversation History */}
        <div
          ref={scrollRef}
          aria-live="polite"
          aria-label="AI Match Centre conversation"
          className={`rounded-xl border border-navy-700/70 bg-navy-950/60 p-3.5 space-y-3 overflow-y-auto ${
            compact ? 'min-h-[180px] max-h-[300px]' : 'min-h-[260px] max-h-[440px]'
          }`}
        >
          {history.length === 0 && !asking && !error && (
            <div className="flex flex-col items-center justify-center py-8 text-center">
              <div className="mb-2.5 flex h-10 w-10 items-center justify-center rounded-xl bg-cyan-400/10 border border-cyan-400/25 text-cyan-400">
                <Bot className="h-5 w-5" />
              </div>
              <p className="text-xs font-semibold text-slate-200">
                Ready for live match analysis
              </p>
              <p className="mt-1 max-w-sm text-[11px] text-slate-400">
                Select a suggested prompt above or ask your own question below. Every answer is
                verified against live PostgreSQL match records.
              </p>
            </div>
          )}

          {history.map((item, idx) => (
            <div key={`${item.timestamp}-${idx}`} className="space-y-2.5 animate-ball-in">
              {/* User Bubble */}
              <div className="flex justify-end">
                <div className="flex items-start gap-2 max-w-[85%] rounded-xl rounded-tr-sm bg-navy-800 border border-navy-700 px-3.5 py-2.5 text-xs text-white">
                  <span className="leading-relaxed">{item.question}</span>
                  <User className="h-3.5 w-3.5 text-live shrink-0 mt-0.5" />
                </div>
              </div>

              {/* AI Bubble */}
              <div className="flex justify-start">
                <div className="max-w-[92%] rounded-xl rounded-tl-sm bg-navy-900/95 border border-cyan-400/25 px-3.5 py-3 space-y-2">
                  <div className="flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wider text-cyan-400">
                    <Bot className="h-3.5 w-3.5" />
                    <span>
                      {!item.grounded
                        ? 'Unavailable'
                        : item.aiPowered
                          ? 'Groq Match Analyst'
                          : 'SQL Stat Engine'}
                    </span>
                  </div>
                  <p className="text-xs leading-relaxed text-slate-100 whitespace-pre-line">
                    {item.answer}
                  </p>
                  <div className="flex flex-wrap items-center gap-2 pt-0.5 text-[10px] border-t border-navy-800">
                    {item.grounded ? (
                      <span className="inline-flex items-center gap-1 text-live font-semibold">
                        <CheckCircle2 className="h-3 w-3" /> Grounded in DB
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-amber-400 font-semibold">
                        <AlertCircle className="h-3 w-3" /> Not in match records
                      </span>
                    )}
                    <span className="text-slate-600">•</span>
                    <span className="text-slate-400">
                      Source:{' '}
                      {!item.grounded
                        ? 'Unavailable'
                        : item.aiPowered
                          ? 'Groq + DB Grounded'
                          : 'SQL Stat Engine'}
                    </span>
                  </div>
                </div>
              </div>
            </div>
          ))}

          {/* Typing / Loading State */}
          {asking && pendingQuestion && (
            <div className="space-y-2.5 animate-ball-in">
              <div className="flex justify-end">
                <div className="flex items-start gap-2 max-w-[85%] rounded-xl rounded-tr-sm bg-navy-800 border border-navy-700 px-3.5 py-2.5 text-xs text-white">
                  <span>{pendingQuestion}</span>
                  <User className="h-3.5 w-3.5 text-live shrink-0 mt-0.5" />
                </div>
              </div>
              <div className="flex justify-start">
                <div className="rounded-xl rounded-tl-sm bg-navy-900/95 border border-cyan-400/25 px-4 py-3 flex items-center gap-2 text-xs text-cyan-300">
                  <Bot className="h-3.5 w-3.5 shrink-0" />
                  <span>Analyzing live match telemetry</span>
                  <span className="inline-flex gap-1 ml-1">
                    <span className="h-1.5 w-1.5 rounded-full bg-cyan-400 animate-bounce" />
                    <span
                      className="h-1.5 w-1.5 rounded-full bg-cyan-400 animate-bounce"
                      style={{ animationDelay: '150ms' }}
                    />
                    <span
                      className="h-1.5 w-1.5 rounded-full bg-cyan-400 animate-bounce"
                      style={{ animationDelay: '300ms' }}
                    />
                  </span>
                </div>
              </div>
            </div>
          )}
        </div>

        {/* Error & Retry State */}
        {error && (
          <div
            role="alert"
            className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-red-500/40 bg-red-500/10 px-3.5 py-2.5 text-xs text-red-300"
          >
            <div className="flex items-center gap-2">
              <AlertCircle className="h-4 w-4 shrink-0" />
              <span>{error}</span>
            </div>
            {lastFailedQuestion && (
              <button
                type="button"
                onClick={() => submitQuestion(lastFailedQuestion)}
                disabled={asking}
                className="inline-flex items-center gap-1 rounded-lg bg-red-500/20 border border-red-500/40 px-2.5 py-1 text-[11px] font-semibold text-red-200 hover:bg-red-500/30 transition"
              >
                <RefreshCw className="h-3 w-3" /> Retry
              </button>
            )}
          </div>
        )}

        {/* Input Form */}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            submitQuestion(question);
          }}
          className="flex items-center gap-2"
        >
          <input
            type="text"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            maxLength={300}
            aria-label="Ask a question about the match"
            placeholder="Ask about run rates, top batters, wickets, or match momentum..."
            className="flex-1 min-w-0 rounded-xl border border-navy-700 bg-navy-950/90 px-3.5 py-2.5 text-xs text-slate-100 placeholder-slate-500 focus:border-cyan-400/70 focus:outline-none transition"
          />
          <button
            type="submit"
            disabled={asking || !question.trim()}
            className="inline-flex h-10 items-center gap-1.5 rounded-xl bg-cyan-400 px-4 text-xs font-bold text-navy-950 hover:bg-cyan-300 active:scale-[0.98] transition disabled:opacity-40 shrink-0"
          >
            <Send className="h-3.5 w-3.5" aria-hidden="true" />
            <span>{asking ? 'Asking' : 'Ask AI'}</span>
          </button>
        </form>
      </div>
    </section>
  );
}
