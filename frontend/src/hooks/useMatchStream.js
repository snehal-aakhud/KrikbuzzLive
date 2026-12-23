import { useCallback, useEffect, useRef, useState } from 'react';
import { api, extractErrorMessage, WS_BASE_URL } from '../lib/api';

const MAX_DISPLAYED_BALLS = 150;
const INITIAL_REPLAY_WINDOW = 30;

function mergeBallsDescending(existing, incoming) {
  const bySeq = new Map();
  for (const b of existing) {
    if (b && Number.isInteger(b.seq)) bySeq.set(b.seq, b);
  }
  for (const b of incoming) {
    if (b && Number.isInteger(b.seq)) bySeq.set(b.seq, b);
  }
  return Array.from(bySeq.values())
    .sort((a, b) => b.seq - a.seq)
    .slice(0, MAX_DISPLAYED_BALLS);
}

/**
 * Hydrates bounded recent state from GET /api/matches/{id} (avoiding unbounded
 * /balls?since=0 downloads on every page load), then connects WebSocket at
 * /ws?matchId=<id>&since=<latestSeq> for gap-free, deduplicated, ordered replay
 * and live streaming. Never fakes score updates.
 */
export function useMatchStream(matchId) {
  const [matchDetail, setMatchDetail] = useState(null);
  const [balls, setBalls] = useState([]);
  const [chatMessages, setChatMessages] = useState([]);
  const [leaderboard, setLeaderboard] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [wsStatus, setWsStatus] = useState('connecting'); // 'live' | 'reconnecting' | 'connecting' | 'offline'
  const [lastBallFlash, setLastBallFlash] = useState(0);
  const [scoredBanner, setScoredBanner] = useState(null);
  const [aiConfigured, setAiConfigured] = useState(false);

  const lastSeqRef = useRef(0);
  const seenSeqsRef = useRef(new Set());
  const wsRef = useRef(null);
  const reconnectTimerRef = useRef(null);
  const connectWsRef = useRef(null);
  const mountedRef = useRef(true);

  const refreshDetail = useCallback(async () => {
    try {
      const { data } = await api.get(`/api/matches/${matchId}`);
      if (!mountedRef.current) return;
      setMatchDetail(data);
    } catch {
      // Non-fatal background refresh
    }
  }, [matchId]);

  const refreshLeaderboard = useCallback(async () => {
    try {
      const { data } = await api.get(`/api/matches/${matchId}/leaderboard`);
      if (mountedRef.current) setLeaderboard(data);
    } catch {
      // Keep previous leaderboard
    }
  }, [matchId]);

  const hydrate = useCallback(async () => {
    setLoading(true);
    setError(null);
    seenSeqsRef.current = new Set();
    lastSeqRef.current = 0;

    try {
      const [detailRes, lbRes, chatRes, healthRes] = await Promise.all([
        api.get(`/api/matches/${matchId}`),
        api.get(`/api/matches/${matchId}/leaderboard`),
        api.get(`/api/matches/${matchId}/chat?limit=50`),
        api.get('/api/health').catch(() => ({ data: { aiConfigured: false } })),
      ]);

      if (!mountedRef.current) return;

      const detail = detailRes.data;
      setMatchDetail(detail);

      // Hydrate strictly from the bounded recentBalls window included in match detail.
      const initialBalls = mergeBallsDescending([], detail?.recentBalls || []);
      let maxSeq = 0;
      for (const b of initialBalls) {
        seenSeqsRef.current.add(b.seq);
        if (b.seq > maxSeq) maxSeq = b.seq;
      }

      if (initialBalls.length > 0) {
        lastSeqRef.current = maxSeq;
      } else {
        // Fallback if recentBalls is empty while match already has history: keep WS replay bounded.
        const reportedLastSeq = detail?.match?.lastSeq || 0;
        lastSeqRef.current =
          reportedLastSeq > 0 ? Math.max(0, reportedLastSeq - INITIAL_REPLAY_WINDOW) : 0;
      }

      setBalls(initialBalls);
      setLeaderboard(lbRes.data || []);
      setChatMessages(chatRes.data || []);
      setAiConfigured(Boolean(healthRes.data?.aiConfigured));
      return true;
    } catch (err) {
      if (!mountedRef.current) return false;
      setError(extractErrorMessage(err, 'Unable to load match data from backend.'));
      return false;
    } finally {
      if (mountedRef.current) setLoading(false);
    }
  }, [matchId]);

  useEffect(() => {
    mountedRef.current = true;
    let attempt = 0;

    const connectWs = () => {
      if (!mountedRef.current) return;
      if (wsRef.current) {
        wsRef.current.onclose = null;
        wsRef.current.close();
      }

      const since = lastSeqRef.current || 0;
      const wsUrl = `${WS_BASE_URL}/ws?matchId=${encodeURIComponent(matchId)}&since=${since}`;
      setWsStatus(attempt === 0 ? 'connecting' : 'reconnecting');

      const socket = new WebSocket(wsUrl);
      wsRef.current = socket;

      socket.onopen = () => {
        if (!mountedRef.current) return;
        attempt = 0;
        setWsStatus('live');
      };

      socket.onmessage = (event) => {
        if (!mountedRef.current) return;
        try {
          const msg = JSON.parse(event.data);

          if (msg.type === 'ball' && msg.ball) {
            const ball = msg.ball;
            if (!Number.isInteger(ball.seq) || seenSeqsRef.current.has(ball.seq)) return;
            seenSeqsRef.current.add(ball.seq);
            if (ball.seq > lastSeqRef.current) {
              lastSeqRef.current = ball.seq;
            }
            setBalls((prev) => mergeBallsDescending(prev, [ball]));
            setLastBallFlash(Date.now());

            if (msg.match) {
              setMatchDetail((prev) => (prev ? { ...prev, match: msg.match } : prev));
            }
            // Refresh scorecard/batters/bowlers accurately from DB
            refreshDetail();
          } else if (msg.type === 'commentary') {
            setBalls((prev) =>
              prev.map((b) =>
                b.seq === msg.seq
                  ? { ...b, commentary: msg.commentary, commentarySource: msg.commentarySource }
                  : b
              )
            );
          } else if (msg.type === 'chat' && msg.message) {
            setChatMessages((prev) => {
              if (prev.some((m) => m.id === msg.message.id)) return prev;
              return [...prev, msg.message].slice(-100);
            });
          } else if (msg.type === 'leaderboard') {
            if (Array.isArray(msg.leaderboard)) {
              setLeaderboard(msg.leaderboard);
            } else {
              refreshLeaderboard();
            }
            if (msg.scoredOver) {
              setScoredBanner({
                over: msg.scoredOver,
                runs: msg.actualRuns,
                bucket: msg.actualBucket,
                at: Date.now(),
              });
            }
          }
        } catch {
          // Ignore malformed frame
        }
      };

      socket.onerror = () => {
        // Trigger close/reconnect handler
      };

      socket.onclose = () => {
        if (!mountedRef.current) return;
        setWsStatus('reconnecting');
        attempt += 1;
        const delay = Math.min(8000, 1000 * Math.pow(1.5, Math.min(attempt, 5)));
        reconnectTimerRef.current = setTimeout(connectWs, delay);
      };
    };

    connectWsRef.current = connectWs;

    hydrate().then((ok) => {
      if (mountedRef.current && ok) connectWs();
    });

    const pingInterval = setInterval(() => {
      if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
        wsRef.current.send('ping');
      }
    }, 25000);

    return () => {
      mountedRef.current = false;
      connectWsRef.current = null;
      clearInterval(pingInterval);
      if (reconnectTimerRef.current) clearTimeout(reconnectTimerRef.current);
      if (wsRef.current) {
        wsRef.current.onclose = null;
        wsRef.current.close();
      }
    };
  }, [matchId, hydrate, refreshDetail, refreshLeaderboard]);

  const retry = useCallback(async () => {
    const ok = await hydrate();
    if (mountedRef.current && ok) {
      connectWsRef.current?.();
    }
  }, [hydrate]);

  const appendChatMessage = useCallback((msg) => {
    setChatMessages((prev) => {
      if (prev.some((m) => m.id === msg.id)) return prev;
      return [...prev, msg].slice(-100);
    });
  }, []);

  return {
    matchDetail,
    match: matchDetail?.match || null,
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
    refreshLeaderboard,
    retry,
    appendChatMessage,
  };
}
