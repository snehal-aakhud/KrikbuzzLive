import React from 'react';
import { Wifi, WifiOff, RefreshCw } from 'lucide-react';

export function StatusBadge({ wsStatus, matchStatus }) {
  if (wsStatus === 'live') {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-full bg-live/15 px-3 py-1 text-xs font-semibold tracking-wide text-live border border-live/30">
        <span className="h-2 w-2 rounded-full bg-live animate-pulse-live shadow-[0_0_8px_#00E676]" />
        {matchStatus === 'INNINGS_BREAK' ? 'BREAK' : matchStatus === 'COMPLETED' ? 'RESULT' : 'LIVE'}
      </span>
    );
  }
  if (wsStatus === 'reconnecting' || wsStatus === 'connecting') {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-full bg-amber-500/15 px-3 py-1 text-xs font-semibold tracking-wide text-amber-400 border border-amber-500/30">
        <RefreshCw className="h-3 w-3 animate-spin" />
        {wsStatus === 'connecting' ? 'CONNECTING' : 'SYNCING'}
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1.5 rounded-full bg-red-500/15 px-3 py-1 text-xs font-semibold tracking-wide text-red-400 border border-red-500/30">
      <WifiOff className="h-3 w-3" />
      OFFLINE
    </span>
  );
}

export function WsMiniIndicator({ wsStatus }) {
  if (wsStatus === 'live') {
    return (
      <span className="hidden sm:inline-flex items-center gap-1.5 text-[11px] font-medium text-live/90">
        <Wifi className="h-3.5 w-3.5" />
        Stream Connected
      </span>
    );
  }
  return (
    <span className="hidden sm:inline-flex items-center gap-1.5 text-[11px] font-medium text-amber-400">
      <RefreshCw className="h-3.5 w-3.5 animate-spin" />
      Reconnecting...
    </span>
  );
}
