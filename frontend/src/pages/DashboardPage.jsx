import React from 'react';
import { useParams } from 'react-router-dom';
import { AlertTriangle, RefreshCw } from 'lucide-react';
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

export function DashboardPage() {
  const { id } = useParams();
  const matchId = id || 'demo';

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

  return (
    <div className="min-h-screen flex flex-col">
      <Navbar
        matchId={matchId}
        wsStatus={wsStatus}
        aiConfigured={aiConfigured}
        onSimulated={refreshDetail}
      />

      <main className="mx-auto w-full max-w-[1440px] flex-1 px-4 py-5 sm:px-6 sm:py-6 space-y-5">
        {loading ? (
          <div className="space-y-5 animate-pulse">
            <div className="h-56 rounded-2xl bg-navy-850 border border-navy-700/60" />
            <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
              <div className="lg:col-span-8 space-y-5">
                <div className="h-96 rounded-2xl bg-navy-850 border border-navy-700/60" />
                <div className="h-64 rounded-2xl bg-navy-850 border border-navy-700/60" />
              </div>
              <div className="lg:col-span-4 space-y-5">
                <div className="h-72 rounded-2xl bg-navy-850 border border-navy-700/60" />
                <div className="h-80 rounded-2xl bg-navy-850 border border-navy-700/60" />
              </div>
            </div>
          </div>
        ) : error ? (
          <div className="panel-card mx-auto max-w-lg p-8 text-center">
            <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-red-500/15 text-red-400">
              <AlertTriangle className="h-6 w-6" />
            </div>
            <h2 className="font-display text-lg font-bold text-white">Unable to Load Match</h2>
            <p className="mt-1.5 text-sm text-slate-400">{error}</p>
            <button
              onClick={retry}
              className="mt-5 inline-flex items-center gap-2 rounded-xl bg-live px-4 py-2 text-xs font-bold text-navy-950 hover:bg-live-dim transition"
            >
              <RefreshCw className="h-3.5 w-3.5" /> Retry Connection
            </button>
          </div>
        ) : (
          <>
            <LiveScoreboard
              matchDetail={matchDetail}
              wsStatus={wsStatus}
              lastBallFlash={lastBallFlash}
            />

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-12 items-start">
              {/* Left / Primary Broadcast Column */}
              <div className="lg:col-span-7 xl:col-span-8 space-y-5">
                <CommentaryFeed balls={balls} />
                <AskMatchPanel matchId={matchId} />
                <ScorecardPanel matchDetail={matchDetail} />
              </div>

              {/* Right / Engagement Column */}
              <div className="lg:col-span-5 xl:col-span-4 space-y-5">
                <PredictionPanel
                  matchId={matchId}
                  match={match}
                  scoredBanner={scoredBanner}
                />
                <LeaderboardPanel leaderboard={leaderboard} />
                <FanChatPanel
                  matchId={matchId}
                  messages={chatMessages}
                  onMessageSent={appendChatMessage}
                />
              </div>
            </div>
          </>
        )}
      </main>

      <footer className="border-t border-navy-800/80 py-4 text-center text-[11px] text-slate-500">
        KRIKBUZZ LIVE • Real-time PostgreSQL &amp; WebSocket Match Centre • Powered by Spring Boot, React &amp; Groq AI
      </footer>

      <AuthModal />
    </div>
  );
}
