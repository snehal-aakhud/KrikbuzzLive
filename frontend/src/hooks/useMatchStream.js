import { useCallback, useEffect, useRef, useState } from 'react';
import { api, extractErrorMessage, WS_BASE_URL } from '../lib/api';

/**
 * Connects REST hydration with a reconnecting WebSocket stream:
 * /ws?matchId=<id>&since=<lastSeq>
 * Deduplicates strictly by ascending integer seq. Never fakes score updates.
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
      const [detailRes, ballsRes, lbRes, chatRes, healthRes] = await Promise.all([
        api.get(`/api/matches/${matchId}`),
        api.get(`/api/matches/${matchId}/balls?since=0`),
        api.get(`/api/matches/${matchId}/leaderboard`),
        api.get(`/api/matches/${matchId}/chat?limit=50`),
        api.get('/api/health').catch(() => ({ data: { aiConfigured: false } })),
      ]);

      if (!mountedRef.current) return;

      setMatchDetail(detailRes.data);
      const initialBalls = ballsRes.data.balls || [];
      for (const b of initialBalls) {
        seenSeqsRef.current.add(b.seq);
        if (b.seq > lastSeqRef.current) lastSeqRef.current = b.seq;
      }
      // Show newest first in commentary feed (cap memory to latest 150)
      setBalls([...initialBalls].reverse().slice(0, 150));
      setLeaderboard(lbRes.data || []);
      setChatMessages(chatRes.data || []);
      setAiConfigured(Boolean(healthRes.data?.aiConfigured));
    } catch (err) {
      if (!mountedRef.current) return;
      setError(extractErrorMessage(err, 'Unable to load match data from backend.'));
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
            if (seenSeqsRef.current.has(ball.seq)) return;
            seenSeqsRef.current.add(ball.seq);
            if (ball.seq > lastSeqRef.current) {
              lastSeqRef.current = ball.seq;
            }
            setBalls((prev) => [ball, ...prev].slice(0, 150));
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

    hydrate().then(() => {
      if (mountedRef.current) connectWs();
    });

    const pingInterval = setInterval(() => {
      if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
        wsRef.current.send('ping');
      }
    }, 25000);

    return () => {
      mountedRef.current = false;
      clearInterval(pingInterval);
      if (reconnectTimerRef.current) clearTimeout(reconnectTimerRef.current);
      if (wsRef.current) {
        wsRef.current.onclose = null;
        wsRef.current.close();
      }
    };
  }, [matchId, hydrate, refreshDetail, refreshLeaderboard]);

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
    retry: hydrate,
    appendChatMessage,
  };
}
