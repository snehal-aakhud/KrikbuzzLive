import React, { useEffect, useRef, useState } from 'react';
import { MessagesSquare, Send, ShieldAlert, AlertTriangle } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { useAuth } from '../context/AuthContext';
import { EmptyState } from './EmptyState';

export function FanChatPanel({ matchId, messages = [], onMessageSent, heightClass = 'h-[430px]' }) {
  const { isAuthenticated, user, openAuthModal } = useAuth();
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [notice, setNotice] = useState(null);
  const bottomRef = useRef(null);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  }, [messages.length]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!isAuthenticated) {
      openAuthModal('login');
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) return;

    setSending(true);
    setNotice(null);
    try {
      const { data } = await api.post(`/api/matches/${matchId}/chat`, { message: trimmed });
      setText('');
      if (onMessageSent) onMessageSent(data);
    } catch (err) {
      const status = err?.response?.status;
      if (status === 422) {
        setNotice({
          type: 'moderation',
          text:
            err?.response?.data?.reason ||
            'Message blocked by AI moderation. Please keep chat respectful.',
        });
      } else if (status === 429) {
        setNotice({
          type: 'error',
          text: extractErrorMessage(err, 'Too many messages. Please wait a few seconds.'),
        });
      } else {
        setNotice({
          type: 'error',
          text: extractErrorMessage(err, 'Failed to send message.'),
        });
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <section className={`panel-card flex flex-col overflow-hidden ${heightClass}`}>
      <div className="flex items-center justify-between border-b border-navy-700/80 bg-navy-900/60 px-4 py-3 sm:px-5 shrink-0">
        <div className="flex items-center gap-2">
          <MessagesSquare className="h-4 w-4 text-live" />
          <h2 className="font-display text-sm font-bold tracking-wide text-white uppercase">
            Live Fan Chat
          </h2>
        </div>
        <span className="text-[10px] font-semibold text-slate-400">
          AI Moderated • 5/10s
        </span>
      </div>

      <div
        role="log"
        aria-live="polite"
        aria-label="Live fan chat messages"
        className="flex-1 overflow-y-auto px-4 py-3 space-y-2.5"
      >
        {messages.length === 0 ? (
          <EmptyState
            icon={MessagesSquare}
            title="Start the conversation"
            description="Cheer your team! Messages are moderated in real time."
          />
        ) : (
          messages.map((m) => {
            const isMe = user && m.userId === user.id;
            return (
              <div
                key={m.id}
                className={`rounded-xl px-3.5 py-2.5 text-xs animate-ball-in ${
                  isMe
                    ? 'bg-live/10 border border-live/30 ml-6'
                    : 'bg-navy-900/85 border border-navy-700/70 mr-6'
                }`}
              >
                <div className="flex items-center justify-between gap-2 mb-1">
                  <span className={`font-semibold ${isMe ? 'text-live' : 'text-cyan-400'}`}>
                    {m.userName}
                    {m.userRole === 'ADMIN' && (
                      <span className="ml-1.5 rounded bg-amber-500/20 px-1.5 py-0.5 text-[9px] font-bold text-amber-300">
                        ADMIN
                      </span>
                    )}
                  </span>
                  <span className="font-mono text-[10px] text-slate-500 tabular-nums">
                    {m.createdAt
                      ? new Date(m.createdAt).toLocaleTimeString([], {
                          hour: '2-digit',
                          minute: '2-digit',
                        })
                      : ''}
                  </span>
                </div>
                <p className="text-slate-100 leading-relaxed break-words">{m.message}</p>
              </div>
            );
          })
        )}
        <div ref={bottomRef} />
      </div>

      {notice && (
        <div
          role="alert"
          className={`mx-3 mb-2 flex items-start gap-2 rounded-lg border px-3 py-2 text-[11px] shrink-0 ${
            notice.type === 'moderation'
              ? 'border-red-500/40 bg-red-500/10 text-red-300'
              : 'border-amber-500/40 bg-amber-500/10 text-amber-300'
          }`}
        >
          {notice.type === 'moderation' ? (
            <ShieldAlert className="h-3.5 w-3.5 shrink-0 mt-0.5" />
          ) : (
            <AlertTriangle className="h-3.5 w-3.5 shrink-0 mt-0.5" />
          )}
          <span>{notice.text}</span>
        </div>
      )}

      <form
        onSubmit={handleSubmit}
        className="border-t border-navy-700/80 bg-navy-900/75 p-3 flex items-center gap-2 shrink-0"
      >
        <input
          type="text"
          value={text}
          onChange={(e) => setText(e.target.value)}
          maxLength={500}
          aria-label="Fan chat message"
          placeholder={isAuthenticated ? 'Drop your reaction...' : 'Log in to join fan chat'}
          className="flex-1 min-w-0 rounded-xl border border-navy-700 bg-navy-950/90 px-3.5 py-2.5 text-xs text-slate-100 placeholder-slate-500 focus:border-live/60 focus:outline-none transition"
        />
        <button
          type="submit"
          aria-label="Send chat message"
          disabled={sending || (isAuthenticated && !text.trim())}
          className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-live text-navy-950 hover:bg-live-dim active:scale-[0.97] transition disabled:opacity-40"
        >
          <Send className="h-4 w-4" aria-hidden="true" />
        </button>
      </form>
    </section>
  );
}
