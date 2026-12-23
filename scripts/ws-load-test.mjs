#!/usr/bin/env node
/**
 * KRIKBUZZ LIVE — External 50-Client WebSocket Load & Integrity Test
 *
 * Uses Node.js 22+ built-in WebSocket client (zero extra dependencies).
 * Verifies:
 *   1. 50 simultaneous clients connect to /ws?matchId=demo&since=<baseline>
 *   2. Every client receives every ball with type="ball" and strictly increasing integer seq
 *   3. Zero gaps, zero duplicates, zero out-of-order deliveries
 *   4. Measures p50, p95, and max fan-out latency against the 1000 ms SLA
 *
 * Optional: pass --trigger with ADMIN_EMAIL & ADMIN_PASSWORD env vars to trigger
 *           a live ball via POST /api/matches/{id}/simulate immediately after connect.
 *           Otherwise waits passively for the always-live 3s simulator.
 *
 * Usage:
 *   node scripts/ws-load-test.mjs
 *   node scripts/ws-load-test.mjs --url ws://localhost:8080 --http http://localhost:8080 --match demo --clients 50 --balls 3
 */

const args = process.argv.slice(2);
function getArg(name, fallback) {
  const idx = args.indexOf(`--${name}`);
  return idx >= 0 && args[idx + 1] ? args[idx + 1] : fallback;
}
const hasFlag = (name) => args.includes(`--${name}`);

const WS_BASE = getArg('url', 'ws://localhost:8080').replace(/\/+$/, '');
const HTTP_BASE = getArg('http', 'http://localhost:8080').replace(/\/+$/, '');
const MATCH_ID = getArg('match', 'demo');
const CLIENT_COUNT = Number(getArg('clients', '50'));
const TARGET_BALLS = Number(getArg('balls', '3'));
const TIMEOUT_MS = Number(getArg('timeout', '25000'));
const TRIGGER_SIM = hasFlag('trigger');
const REPLAY_COUNT = Number(getArg('replay', '0'));

if (typeof WebSocket === 'undefined') {
  console.error('Error: Node.js 22+ with global WebSocket is required.');
  process.exit(1);
}

async function fetchJson(url, options = {}) {
  const res = await fetch(url, options);
  if (!res.ok) {
    const body = await res.text().catch(() => '');
    throw new Error(`${res.status} ${res.statusText} for ${url}: ${body}`);
  }
  return res.json();
}

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[idx];
}

async function main() {
  console.log(`=== KRIKBUZZ LIVE WebSocket Load Test ===`);
  console.log(`Target: ${WS_BASE}/ws?matchId=${MATCH_ID} | Clients: ${CLIENT_COUNT} | Live balls to observe: ${TARGET_BALLS}`);

  const baselineResp = await fetchJson(`${HTTP_BASE}/api/matches/${encodeURIComponent(MATCH_ID)}/balls?since=999999999`);
  const baselineSeq = baselineResp.lastSeq ?? 0;
  const connectSince = Math.max(0, baselineSeq - REPLAY_COUNT);
  const expectedFirstLiveSeq = baselineSeq + 1;
  const expectedLastLiveSeq = baselineSeq + TARGET_BALLS;

  console.log(`Baseline lastSeq=${baselineSeq} | Connecting with since=${connectSince} (replay=${baselineSeq - connectSince})`);

  let adminToken = null;
  if (TRIGGER_SIM) {
    const email = process.env.ADMIN_EMAIL;
    const password = process.env.ADMIN_PASSWORD;
    if (!email || !password) {
      throw new Error('--trigger requires ADMIN_EMAIL and ADMIN_PASSWORD environment variables.');
    }
    const login = await fetchJson(`${HTTP_BASE}/api/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    });
    adminToken = login.token;
  }

  const clientStats = [];
  const arrivalBySeq = new Map(); // seq -> { firstMs, times: number[] }
  const sockets = [];
  let doneResolve;
  const allDone = new Promise((resolve) => { doneResolve = resolve; });
  let completedClients = 0;

  const openPromises = [];
  for (let i = 0; i < CLIENT_COUNT; i++) {
    const stat = {
      id: i,
      seqs: [],
      duplicates: 0,
      outOfOrder: 0,
      gaps: 0,
      badType: 0,
      lastSeq: connectSince,
      done: false,
    };
    clientStats.push(stat);

    const wsUrl = `${WS_BASE}/ws?matchId=${encodeURIComponent(MATCH_ID)}&since=${connectSince}`;
    const socket = new WebSocket(wsUrl);
    sockets.push(socket);

    openPromises.push(new Promise((resolve, reject) => {
      const openTimer = setTimeout(() => reject(new Error(`Client ${i} open timeout`)), 8000);
      socket.addEventListener('open', () => {
        clearTimeout(openTimer);
        resolve();
      });
      socket.addEventListener('error', (err) => {
        clearTimeout(openTimer);
        reject(new Error(`Client ${i} error: ${err?.message || 'WS failed'}`));
      });
    }));

    socket.addEventListener('message', (event) => {
      let msg;
      try {
        msg = JSON.parse(event.data);
      } catch {
        stat.badType++;
        return;
      }
      if (msg.type !== 'ball') return;

      const seq = msg.seq;
      if (!Number.isInteger(seq)) {
        stat.badType++;
        return;
      }

      const now = performance.now();
      if (stat.seqs.includes(seq)) {
        stat.duplicates++;
        return;
      }
      if (seq < stat.lastSeq) {
        stat.outOfOrder++;
      } else if (seq > stat.lastSeq + 1) {
        stat.gaps += (seq - stat.lastSeq - 1);
      }
      stat.lastSeq = Math.max(stat.lastSeq, seq);
      stat.seqs.push(seq);

      if (seq >= expectedFirstLiveSeq && seq <= expectedLastLiveSeq) {
        let tracker = arrivalBySeq.get(seq);
        if (!tracker) {
          tracker = { firstMs: now, times: [] };
          arrivalBySeq.set(seq, tracker);
        }
        tracker.times.push(now);
      }

      if (!stat.done && stat.lastSeq >= expectedLastLiveSeq) {
        stat.done = true;
        completedClients++;
        if (completedClients === CLIENT_COUNT) {
          doneResolve();
        }
      }
    });
  }

  await Promise.all(openPromises);
  console.log(`All ${CLIENT_COUNT}/${CLIENT_COUNT} WebSocket connections opened.`);

  if (TRIGGER_SIM && adminToken) {
    for (let b = 0; b < TARGET_BALLS; b++) {
      await fetchJson(`${HTTP_BASE}/api/matches/${encodeURIComponent(MATCH_ID)}/simulate`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${adminToken}`,
        },
        body: JSON.stringify({ count: 1 }),
      });
      if (b < TARGET_BALLS - 1) {
        await new Promise((r) => setTimeout(r, 250));
      }
    }
  }

  const timeoutPromise = new Promise((_, reject) =>
    setTimeout(() => reject(new Error(`Timed out after ${TIMEOUT_MS}ms (${completedClients}/${CLIENT_COUNT} completed)`)), TIMEOUT_MS)
  );

  let timedOut = false;
  try {
    await Promise.race([allDone, timeoutPromise]);
  } catch (err) {
    timedOut = true;
    console.error(err.message);
  } finally {
    for (const s of sockets) {
      try { s.close(); } catch { /* ignore */ }
    }
  }

  const totalDuplicates = clientStats.reduce((s, c) => s + c.duplicates, 0);
  const totalOutOfOrder = clientStats.reduce((s, c) => s + c.outOfOrder, 0);
  const totalGaps = clientStats.reduce((s, c) => s + c.gaps, 0);
  const totalBadType = clientStats.reduce((s, c) => s + c.badType, 0);

  let maxSpreadMs = 0;
  console.log('\nPer-ball fan-out spread (first client -> last client):');
  for (let seq = expectedFirstLiveSeq; seq <= expectedLastLiveSeq; seq++) {
    const tracker = arrivalBySeq.get(seq);
    if (!tracker) {
      console.log(`  seq #${seq}: 0/${CLIENT_COUNT} received`);
      continue;
    }
    const spreads = tracker.times.map((t) => t - tracker.firstMs).sort((a, b) => a - b);
    const p50 = percentile(spreads, 50).toFixed(1);
    const p95 = percentile(spreads, 95).toFixed(1);
    const max = spreads[spreads.length - 1];
    maxSpreadMs = Math.max(maxSpreadMs, max);
    console.log(`  seq #${seq}: ${tracker.times.length}/${CLIENT_COUNT} received | p50=${p50}ms | p95=${p95}ms | max=${max.toFixed(1)}ms`);
  }

  console.log('\nIntegrity summary:');
  console.log(`  Completed clients : ${completedClients}/${CLIENT_COUNT}`);
  console.log(`  Duplicates        : ${totalDuplicates}`);
  console.log(`  Out-of-order      : ${totalOutOfOrder}`);
  console.log(`  Gaps              : ${totalGaps}`);
  console.log(`  Invalid messages  : ${totalBadType}`);
  console.log(`  Max fan-out spread: ${maxSpreadMs.toFixed(1)}ms (SLA: <= 1000ms)`);

  const passed =
    !timedOut &&
    completedClients === CLIENT_COUNT &&
    totalDuplicates === 0 &&
    totalOutOfOrder === 0 &&
    totalGaps === 0 &&
    totalBadType === 0 &&
    maxSpreadMs <= 1000;

  console.log(`\nRESULT: ${passed ? 'PASS' : 'FAIL'}`);
  process.exit(passed ? 0 : 1);
}

main().catch((err) => {
  console.error('Load test failed:', err.message);
  process.exit(1);
});
