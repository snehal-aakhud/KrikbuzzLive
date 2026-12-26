import React, { useCallback, useEffect, useState } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  RefreshCw,
  LayoutDashboard,
  ClipboardList,
  MessageSquareText,
  Target,
  Sparkles,
  MessagesSquare,
  WifiOff,
} from 'lucide-react';
import { useMatchStream } from '../hooks/useMatchStream';
import { Navbar } from '../components/Navbar';
import { LiveScoreboard } from '../components/LiveScoreboard';
import { ScorecardPanel } from '../components/ScorecardPanel';
import { CommentaryFeed } from '../components/CommentaryFeed';
import { PredictionPanel } from '../components/PredictionPanel';
import { LeaderboardPanel } from '../components/LeaderboardPanel';
import { FanChatPanel } from '../components/FanChatPanel';
import { AskMatchPanel } from '../components/AskMatchPanel';
import { AuthModal } from '../components/AuthModal';
import { Toast } from '../components/Toast';

const MATCH_TABS = [
  { id: 'overview', label: 'Overview', icon: LayoutDashboard },
  { id: 'scorecard', label: 'Scorecard', icon: ClipboardList },
  { id: 'commentary', label: 'Ball-by-ball', icon: MessageSquareText },
  { id: 'predictions', label: 'Predictions', icon: Target },
  { id: 'ai', label: 'AI Match Centre', icon: Sparkles },
  { id: 'chat', label: 'Fan Chat', icon: MessagesSquare },
];

const VALID_TABS = new Set(MATCH_TABS.map((t) => t.id).concat('leaderboard'));

export function DashboardPage() {
  const { id } = useParams();
  const matchId = id || 'demo';
  const [searchParams, setSearchParams] = useSearchParams();
  const rawTab = searchParams.get('tab');
  const activeTab = VALID_TABS.has(rawTab) ? rawTab : 'overview';

  const [toast, setToast] = useState(null);

  const notify = useCallback((type, message) => {
    setToast({ type, message, id: Date.now() });
  }, []);

  const selectTab = useCallback(
    (tabId) => {
      if (tabId === 'overview') {
        setSearchParams({}, { replace: true });
      } else {
        setSearchParams({ tab: tabId }, { replace: true });
      }
    },
    [setSearchParams]
  );

  const {
    matchDetail,
    match,
    balls,
    chatMessages,
    leaderboard,
    loading,
    error,
    wsStatus,
    lastBallFlash,
    scoredBanner,
    aiConfigured,
    refreshDetail,
    retry,
    appendChatMessage,
  } = useMatchStream(matchId);

  useEffect(() => {
    if (scoredBanner?.over) {
      notify(
        'info',
        `Over ${scoredBanner.over} completed: ${scoredBanner.runs} runs (${scoredBanner.bucket})`
      );
    }
  }, [scoredBanner?.at, scoredBanner?.over, scoredBanner?.runs, scoredBanner?.bucket, notify]);

  return (
    <div className="min-h-screen flex flex-col">
      <Navbar
        matchId={matchId}
        wsStatus={wsStatus}
        aiConfigured={aiConfigured}
        onSimulated={refreshDetail}
        activeTab={activeTab}
        onSelectTab={selectTab}
      />

      <main className="mx-auto w-full max-w-[1440px] flex-1 px-4 py-5 sm:px-6 sm:py-6 space-y-5">
        {loading ? (
          <div className="space-y-5 animate-pulse" aria-label="Loading match centre">
            <div className="h-56 rounded-xl bg-navy-850 border border-navy-700/70" />
            <div className="h-11 rounded-xl bg-navy-850 border border-navy-700/70" />
            <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
              <div className="lg:col-span-8 space-y-5">
                <div className="h-96 rounded-xl bg-navy-850 border border-navy-700/70" />
                <div className="h-64 rounded-xl bg-navy-850 border border-navy-700/70" />
              </div>
              <div className="lg:col-span-4 space-y-5">
                <div className="h-72 rounded-xl bg-navy-850 border border-navy-700/70" />
                <div className="h-80 rounded-xl bg-navy-850 border border-navy-700/70" />
              </div>
            </div>
          </div>
        ) : error ? (
          <div className="panel-card mx-auto max-w-lg p-8 text-center">
            <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-xl bg-red-500/15 border border-red-500/30 text-red-400">
              <AlertTriangle className="h-6 w-6" />
            </div>
            <h2 className="font-display text-lg font-bold text-white">Unable to Load Match</h2>
            <p className="mt-1.5 text-xs text-slate-400 leading-relaxed">{error}</p>
            <button
              onClick={retry}
              className="mt-5 inline-flex items-center gap-2 rounded-lg bg-live px-4 py-2.5 text-xs font-bold text-navy-950 hover:bg-live-dim transition"
            >
              <RefreshCw className="h-3.5 w-3.5" /> Retry Connection
            </button>
          </div>
        ) : (
          <>
            {wsStatus === 'reconnecting' && (
              <div
                role="status"
                className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-amber-500/35 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-200"
              >
                <div className="flex items-center gap-2">
                  <WifiOff className="h-4 w-4 text-amber-400 shrink-0" />
                  <span>
                    Live WebSocket stream interrupted. Reconnecting automatically without losing
                    deliveries...
                  </span>
                </div>
                <button
                  onClick={retry}
                  className="inline-flex items-center gap-1 rounded-md bg-amber-500/20 border border-amber-500/40 px-2.5 py-1 text-[11px] font-semibold text-amber-200 hover:bg-amber-500/30 transition"
                >
                  <RefreshCw className="h-3 w-3" /> Sync Now
                </button>
              </div>
            )}

            <LiveScoreboard
              matchDetail={matchDetail}
              wsStatus={wsStatus}
              lastBallFlash={lastBallFlash}
            />

            {/* Match Navigation Tabs */}
            <div className="border-b border-navy-700/80">
              <div
                role="tablist"
                aria-label="Match Centre sections"
                className="flex items-center gap-1 overflow-x-auto pb-2 no-scrollbar"
              >
                {MATCH_TABS.map((t) => {
                  const Icon = t.icon;
                  const isSelected = activeTab === t.id;
                  return (
                    <button
                      key={t.id}
                      role="tab"
                      aria-selected={isSelected}
                      onClick={() => selectTab(t.id)}
                      className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3.5 py-2 text-xs font-semibold transition shrink-0 min-h-[38px] ${
                        isSelected
                          ? t.id === 'ai'
                            ? 'bg-cyan-400/15 text-cyan-400 border border-cyan-400/40'
                            : 'bg-live/15 text-live border border-live/40'
                          : 'text-slate-400 hover:text-white hover:bg-navy-800/60 border border-transparent'
                      }`}
                    >
                      <Icon className="h-3.5 w-3.5 shrink-0" />
                      {t.label}
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Tab Views */}
            {activeTab === 'overview' && (
              <div className="grid grid-cols-1 gap-5 lg:grid-cols-12 items-start">
                <div className="lg:col-span-7 xl:col-span-8 space-y-5">
                  <CommentaryFeed balls={balls} />
                  <AskMatchPanel matchId={matchId} aiConfigured={aiConfigured} compact />
                  <ScorecardPanel matchDetail={matchDetail} />
                </div>

                <div className="lg:col-span-5 xl:col-span-4 space-y-5">
                  <PredictionPanel
                    matchId={matchId}
                    match={match}
                    scoredBanner={scoredBanner}
                    onNotify={notify}
                  />
                  <LeaderboardPanel leaderboard={leaderboard} />
                  <FanChatPanel
                    matchId={matchId}
                    messages={chatMessages}
                    onMessageSent={appendChatMessage}
                  />
                </div>
              </div>
            )}

            {activeTab === 'scorecard' && <ScorecardPanel matchDetail={matchDetail} />}

            {activeTab === 'commentary' && (
              <CommentaryFeed balls={balls} maxHeightClass="max-h-[720px]" />
            )}

            {activeTab === 'predictions' && (
              <div className="grid grid-cols-1 gap-5 lg:grid-cols-12 items-start">
                <div className="lg:col-span-6">
                  <PredictionPanel
                    matchId={matchId}
                    match={match}
                    scoredBanner={scoredBanner}
                    onNotify={notify}
                  />
                </div>
                <div className="lg:col-span-6">
                  <LeaderboardPanel leaderboard={leaderboard} expanded />
                </div>
              </div>
            )}

            {activeTab === 'leaderboard' && (
              <LeaderboardPanel leaderboard={leaderboard} expanded />
            )}

            {activeTab === 'ai' && (
              <AskMatchPanel matchId={matchId} aiConfigured={aiConfigured} />
            )}

            {activeTab === 'chat' && (
              <FanChatPanel
                matchId={matchId}
                messages={chatMessages}
                onMessageSent={appendChatMessage}
                heightClass="h-[600px]"
              />
            )}
          </>
        )}
      </main>

      <footer className="border-t border-navy-800/80 py-4 text-center text-[11px] text-slate-500 px-4">
        KRIKBUZZ LIVE • Real-time PostgreSQL &amp; WebSocket Match Centre • Spring Boot, React &amp; Groq AI
      </footer>

      <AuthModal />
      <Toast toast={toast} onDismiss={() => setToast(null)} />
    </div>
  );
}
