import React, { useState } from 'react';
import { Sparkles, Send, CheckCircle2, HelpCircle, AlertCircle } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';

const QUICK_QUESTIONS = [
  'Who is the top scorer?',
  'Who has the most wickets?',
  'What is the current run rate?',
  'How many extras have been conceded?',
];

export function AskMatchPanel({ matchId }) {
  const [question, setQuestion] = useState('');
  const [asking, setAsking] = useState(false);
  const [history, setHistory] = useState([]);
  const [error, setError] = useState(null);

  const submitQuestion = async (rawQuestion) => {
    const q = rawQuestion.trim();
    if (!q || asking) return;
    setAsking(true);
    setError(null);
    try {
      const { data } = await api.post(`/api/matches/${matchId}/ask`, { question: q });
      setHistory((prev) => [data, ...prev].slice(0, 6));
      setQuestion('');
    } catch (err) {
      setError(extractErrorMessage(err, 'Unable to reach AI assistant.'));
    } finally {
      setAsking(false);
    }
  };

  return (
    <section className="panel-card overflow-hidden">
      <div className="flex items-center justify-between border-b border-navy-700/70 px-4 py-3 sm:px-5">
        <div className="flex items-center gap-2">
          <Sparkles className="h-4 w-4 text-sky-400" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Ask the Match AI
          </h2>
        </div>
        <span className="rounded-full bg-sky-500/15 border border-sky-400/30 px-2 py-0.5 text-[10px] font-semibold text-sky-300">
          DB-Grounded
        </span>
      </div>

      <div className="p-4 sm:p-5 space-y-3">
        <p className="text-xs text-slate-400">
          Ask any live stat question. Answers are strictly grounded in PostgreSQL match records.
        </p>

        {/* Suggested prompts */}
        <div className="flex flex-wrap gap-1.5">
          {QUICK_QUESTIONS.map((q) => (
            <button
              key={q}
              onClick={() => submitQuestion(q)}
              disabled={asking}
              className="rounded-full border border-navy-700 bg-navy-900/80 px-2.5 py-1 text-[11px] text-slate-300 hover:border-sky-400/50 hover:text-sky-200 transition disabled:opacity-50"
            >
              {q}
            </button>
          ))}
        </div>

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
            placeholder="e.g. Who is the top scorer?"
            className="flex-1 rounded-xl border border-navy-700 bg-navy-950/90 px-3 py-2 text-xs text-slate-100 placeholder-slate-500 focus:border-sky-400/60 focus:outline-none transition"
          />
          <button
            type="submit"
            disabled={asking || !question.trim()}
            className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-sky-500 px-3.5 text-xs font-bold text-navy-950 hover:bg-sky-400 transition disabled:opacity-40"
          >
            <Send className="h-3.5 w-3.5" aria-hidden="true" />
            {asking ? '...' : 'Ask'}
          </button>
        </form>

        {error && (
          <div role="alert" className="flex items-center gap-2 rounded-xl border border-red-500/35 bg-red-500/10 px-3 py-2 text-xs text-red-300">
            <AlertCircle className="h-4 w-4 shrink-0" />
            <span>{error}</span>
          </div>
        )}

        {history.length > 0 && (
          <div className="space-y-2.5 pt-1 max-h-[260px] overflow-y-auto pr-1">
            {history.map((item, idx) => (
              <div
                key={`${item.timestamp}-${idx}`}
                className="rounded-xl border border-navy-700/70 bg-navy-900/70 p-3 space-y-1.5 animate-ball-in"
              >
                <p className="text-[11px] font-semibold text-sky-300 flex items-center gap-1.5">
                  <HelpCircle className="h-3.5 w-3.5 shrink-0" />
                  {item.question}
                </p>
                <p className="text-xs leading-relaxed text-slate-100">{item.answer}</p>
                <div className="flex flex-wrap items-center gap-2 pt-0.5 text-[10px]">
                  {item.grounded ? (
                    <span className="inline-flex items-center gap-1 text-live font-medium">
                      <CheckCircle2 className="h-3 w-3" /> Grounded in DB
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 text-amber-400 font-medium">
                      <AlertCircle className="h-3 w-3" /> Not in match records
                    </span>
                  )}
                  <span className="text-slate-500">•</span>
                  <span className="text-slate-400">
                    {item.aiPowered ? 'Groq AI' : 'SQL Stat Engine'}
                  </span>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </section>
  );
}
