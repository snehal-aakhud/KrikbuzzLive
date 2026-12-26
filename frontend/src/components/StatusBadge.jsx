import React from 'react';
import { Wifi, WifiOff, RefreshCw } from 'lucide-react';

export function StatusBadge({ wsStatus, matchStatus }) {
  if (wsStatus === 'live') {
    const isCompleted = matchStatus === 'COMPLETED';
    const isBreak = matchStatus === 'INNINGS_BREAK';
    return (
      <span
        className={`inline-flex items-center gap-1.5 rounded-md px-2.5 py-1 text-[11px] font-bold uppercase tracking-wider border ${
          isCompleted
            ? 'bg-cyan-400/15 text-cyan-400 border-cyan-400/35'
            : isBreak
            ? 'bg-amber-500/15 text-amber-300 border-amber-500/35'
            : 'bg-live/15 text-live border-live/35'
        }`}
      >
        {!isCompleted && (
          <span
            className={`h-1.5 w-1.5 rounded-full animate-pulse-live ${
              isBreak ? 'bg-amber-400' : 'bg-live'
            }`}
          />
        )}
        {isBreak ? 'INNINGS BREAK' : isCompleted ? 'FINAL RESULT' : 'LIVE'}
      </span>
    );
  }
  if (wsStatus === 'reconnecting' || wsStatus === 'connecting') {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-md bg-amber-500/15 px-2.5 py-1 text-[11px] font-bold uppercase tracking-wider text-amber-300 border border-amber-500/35">
        <RefreshCw className="h-3 w-3 animate-spin" />
        {wsStatus === 'connecting' ? 'CONNECTING' : 'RECONNECTING'}
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1.5 rounded-md bg-red-500/15 px-2.5 py-1 text-[11px] font-bold uppercase tracking-wider text-red-400 border border-red-500/35">
      <WifiOff className="h-3 w-3" />
      OFFLINE
    </span>
  );
}

export function WsMiniIndicator({ wsStatus }) {
  if (wsStatus === 'live') {
    return (
      <span className="hidden xl:inline-flex items-center gap-1.5 rounded-md border border-cyan-400/25 bg-cyan-400/10 px-2.5 py-1 text-[11px] font-medium text-cyan-400">
        <Wifi className="h-3 w-3" />
        Live Feed
      </span>
    );
  }
  return (
    <span className="hidden sm:inline-flex items-center gap-1.5 rounded-md border border-amber-500/30 bg-amber-500/10 px-2.5 py-1 text-[11px] font-medium text-amber-300">
      <RefreshCw className="h-3 w-3 animate-spin" />
      Reconnecting...
    </span>
  );
}
