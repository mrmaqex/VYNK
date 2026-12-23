#!/usr/bin/env node
'use strict';

/*
 * VYNK gateway 0.1.0
 * Zero-dependency Node.js service with two jobs:
 *   1. TLS compatibility reverse proxy for very old Android (API 8-15): /sb/* -> SUPABASE_URL/*
 *   2. RTC allocation + UDP relay for PCMU (G.711 u-law) audio calls.
 */

const http = require('http');
const https = require('https');
const fs = require('fs');
const dgram = require('dgram');
const crypto = require('crypto');
const { URL } = require('url');

const VERSION = '0.1.0';

function envInt(name, fallback) {
  const raw = process.env[name];
  if (raw === undefined || raw === '') return fallback;
  const n = parseInt(raw, 10);
  return Number.isFinite(n) ? n : fallback;
}

const config = {
  port: envInt('PORT', 8787),
  publicHost: (process.env.PUBLIC_HOST || '').trim(),
  supabaseUrl: (process.env.SUPABASE_URL || '').trim().replace(/\/+$/, ''),
  supabaseAnonKey: (process.env.SUPABASE_ANON_KEY || '').trim(),
  tlsCert: (process.env.TLS_CERT || '').trim(),
  tlsKey: (process.env.TLS_KEY || '').trim(),
  tlsMinVersion: (process.env.TLS_MIN_VERSION || 'TLSv1').trim(),
  // GCM suites first (modern clients), then CBC suites so Android 2.2 - 4.4 devices can connect with TLS 1.0 / 1.2.
  tlsCiphers: (process.env.TLS_CIPHERS || 'ECDHE-RSA-AES128-GCM-SHA256:ECDHE-RSA-AES256-GCM-SHA384:AES128-GCM-SHA256:AES256-GCM-SHA384:ECDHE-RSA-AES128-SHA256:ECDHE-RSA-AES256-SHA384:ECDHE-RSA-AES128-SHA:ECDHE-RSA-AES256-SHA:AES128-SHA256:AES128-SHA:AES256-SHA:DES-CBC3-SHA:@SECLEVEL=0').trim(),
  devAllowAny: process.env.RTC_DEV_ALLOW_ANY === '1',
  relayPortMin: envInt('RELAY_PORT_MIN', 30000),
  relayPortMax: envInt('RELAY_PORT_MAX', 31000),
  proxyTimeoutMs: envInt('PROXY_TIMEOUT_MS', 60000),
  sessionIdleMs: 90000,
  sessionMaxAgeMs: 600000,
  prepareTtlSec: 120,
  maxBytes: 1500,
  maxJsonBody: 256 * 1024,
};

// ---------------------------------------------------------------------------
// Small helpers
// ---------------------------------------------------------------------------

function log(msg) {
  // Never log tokens, Authorization headers or message bodies.
  console.log(new Date().toISOString() + ' ' + msg);
}

function sendJson(res, status, obj) {
  if (res.headersSent) {
    try { res.end(); } catch (_) { /* ignore */ }
    return;
  }
  const body = Buffer.from(JSON.stringify(obj));
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': body.length,
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function readBody(req, limit) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (c) => {
      total += c.length;
      if (total > limit) {
        reject(Object.assign(new Error('body_too_large'), { statusCode: 413 }));
        req.destroy();
        return;
      }
      chunks.push(c);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

function hostWithoutPort(hostHeader) {
  if (!hostHeader) return '127.0.0.1';
  const h = String(hostHeader).trim();
  if (h.startsWith('[')) {
    const end = h.indexOf(']');
    return end > 0 ? h.slice(0, end + 1) : h;
  }
  const idx = h.lastIndexOf(':');
  return idx > 0 ? h.slice(0, idx) : h;
}

function randomId() {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID();
  return crypto.randomBytes(16).toString('hex');
}

// ---------------------------------------------------------------------------
// 1. TLS compatibility reverse proxy: /sb/* -> SUPABASE_URL/*
// ---------------------------------------------------------------------------

function proxyToSupabase(req, res) {
  if (!config.supabaseUrl) {
    sendJson(res, 503, { error: 'proxy_not_configured', message: 'SUPABASE_URL is not set' });
    return;
  }
  const rest = req.url.length > 3 ? req.url.slice(3) : '/';
  let target;
  try {
    target = new URL(config.supabaseUrl + rest);
  } catch (e) {
    sendJson(res, 500, { error: 'bad_supabase_url' });
    return;
  }
  const lib = target.protocol === 'https:' ? https : http;
  const headers = {};
  for (const key of Object.keys(req.headers)) {
    const lk = key.toLowerCase();
    if (lk === 'host' || lk === 'connection' || lk === 'content-length' || lk === 'transfer-encoding') continue;
    headers[key] = req.headers[key];
  }
  headers['accept-encoding'] = 'identity';
  const options = {
    protocol: target.protocol,
    hostname: target.hostname,
    port: target.port || (target.protocol === 'https:' ? 443 : 80),
    method: req.method,
    path: target.pathname + target.search,
    headers,
    timeout: config.proxyTimeoutMs,
  };
  const upstream = lib.request(options, (ur) => {
    res.writeHead(ur.statusCode || 502, ur.headers);
    ur.pipe(res);
  });
  upstream.on('timeout', () => {
    upstream.destroy(Object.assign(new Error('upstream_timeout'), { code: 'ETIMEDOUT' }));
  });
  upstream.on('error', (err) => {
    if (!res.headersSent) {
      const isTimeout = err && (err.code === 'ETIMEDOUT' || err.message === 'upstream_timeout');
      sendJson(res, isTimeout ? 504 : 502, { error: isTimeout ? 'upstream_timeout' : 'bad_gateway' });
    } else {
      try { res.destroy(); } catch (_) { /* ignore */ }
    }
  });
  req.on('aborted', () => {
    try { upstream.destroy(); } catch (_) { /* ignore */ }
  });
  req.pipe(upstream);
}

// ---------------------------------------------------------------------------
// 2. Auth check for /rtc/prepare
// ---------------------------------------------------------------------------

function verifySupabaseToken(authHeader) {
  return new Promise((resolve) => {
    if (config.devAllowAny) {
      resolve({ id: 'dev-user' });
      return;
    }
    if (!config.supabaseUrl || !config.supabaseAnonKey) {
      resolve(null);
      return;
    }
    if (!authHeader || !/^Bearer\s+\S+/i.test(authHeader)) {
      resolve(null);
      return;
    }
    let target;
    try {
      target = new URL(config.supabaseUrl + '/auth/v1/user');
    } catch (e) {
      resolve(null);
      return;
    }
    const lib = target.protocol === 'https:' ? https : http;
    const req = lib.request({
      protocol: target.protocol,
      hostname: target.hostname,
      port: target.port || (target.protocol === 'https:' ? 443 : 80),
      method: 'GET',
      path: target.pathname + target.search,
      headers: {
        apikey: config.supabaseAnonKey,
        authorization: authHeader,
        accept: 'application/json',
      },
      timeout: 10000,
    }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        if (res.statusCode !== 200) {
          resolve(null);
          return;
        }
        try {
          const user = JSON.parse(Buffer.concat(chunks).toString('utf8'));
          resolve(user && user.id ? user : null);
        } catch (e) {
          resolve(null);
        }
      });
    });
    req.on('timeout', () => req.destroy(new Error('auth_timeout')));
    req.on('error', () => resolve(null));
    req.end();
  });
}

// ---------------------------------------------------------------------------
// 3. RTC sessions and UDP relay
// ---------------------------------------------------------------------------

/** @type {Map<string, any>} */
const sessions = new Map();
/** @type {Set<number>} */
const usedPorts = new Set();

function closeSocketQuietly(socket) {
  if (!socket) return;
  try { socket.close(); } catch (_) { /* ignore */ }
}

function closeSession(session, reason) {
  if (!session || session.closed) return;
  session.closed = true;
  sessions.delete(session.id);
  usedPorts.delete(session.callerPort);
  usedPorts.delete(session.calleePort);
  closeSocketQuietly(session.caller && session.caller.socket);
  closeSocketQuietly(session.callee && session.callee.socket);
  log('rtc session closed (' + (reason || 'closed') + '), active=' + sessions.size);
}

function bindUdpOnPort(port) {
  return new Promise((resolve, reject) => {
    const socket = dgram.createSocket({ type: 'udp4', reuseAddr: false });
    const onError = (err) => {
      socket.removeListener('listening', onListening);
      closeSocketQuietly(socket);
      reject(err);
    };
    const onListening = () => {
      socket.removeListener('error', onError);
      resolve(socket);
    };
    socket.once('error', onError);
    socket.once('listening', onListening);
    socket.bind(port, '0.0.0.0');
  });
}

async function allocateRelayPorts() {
  const min = config.relayPortMin;
  const max = config.relayPortMax;
  const span = max - min + 1;
  if (span < 2) throw new Error('relay_port_range_too_small');
  const first = Math.floor(Math.random() * span);
  for (let attempt = 0; attempt < 400; attempt++) {
    const p1 = min + ((first + attempt) % span);
    if (usedPorts.has(p1)) continue;
    let s1 = null;
    try {
      s1 = await bindUdpOnPort(p1);
    } catch (e) {
      continue;
    }
    for (let k = 1; k < span; k++) {
      const p2 = min + ((first + attempt + k * 7) % span);
      if (p2 === p1 || usedPorts.has(p2)) continue;
      let s2 = null;
      try {
        s2 = await bindUdpOnPort(p2);
      } catch (e) {
        continue;
      }
      usedPorts.add(p1);
      usedPorts.add(p2);
      return { callerSocket: s1, callerPort: p1, calleeSocket: s2, calleePort: p2 };
    }
    closeSocketQuietly(s1);
  }
  throw new Error('no_free_relay_ports');
}

function isPing(buf) {
  return buf.length >= 4 && buf[0] === 0x50 && buf[1] === 0x49 && buf[2] === 0x4e && buf[3] === 0x47; // "PING"
}

async function createRelaySession() {
  const ports = await allocateRelayPorts();
  const session = {
    id: randomId(),
    createdAt: Date.now(),
    lastActivity: Date.now(),
    closed: false,
    callerToken: crypto.randomBytes(16).toString('hex'),
    calleeToken: crypto.randomBytes(16).toString('hex'),
    callerPort: ports.callerPort,
    calleePort: ports.calleePort,
    caller: { socket: ports.callerSocket, peer: null },
    callee: { socket: ports.calleeSocket, peer: null },
  };
  sessions.set(session.id, session);

  const onDatagram = (sideName, otherName) => (msg, rinfo) => {
    if (session.closed) return;
    const side = session[sideName];
    const other = session[otherName];
    session.lastActivity = Date.now();

    // Learn the peer address for this side from its first datagram (or PING).
    if (!side.peer) {
      side.peer = { address: rinfo.address, port: rinfo.port };
    }

    if (isPing(msg)) {
      const reply = Buffer.from('PONG');
      side.socket.send(reply, rinfo.port, rinfo.address, () => {});
      return;
    }
    if (msg.length > config.maxBytes) return;
    const peer = other.peer || side.peer; // if the other side is not known yet, echo to sender
    if (!peer) return;
    try {
      side.socket.send(msg, peer.port, peer.address, () => {});
    } catch (e) {
      /* ignore transient send errors */
    }
  };

  session.caller.socket.on('message', onDatagram('caller', 'callee'));
  session.callee.socket.on('message', onDatagram('callee', 'caller'));
  session.caller.socket.on('error', () => closeSession(session, 'caller_socket_error'));
  session.callee.socket.on('error', () => closeSession(session, 'callee_socket_error'));
  // Note: no 'error' listener is added twice; both sockets report errors safely.
  log('rtc session created, ports=' + session.callerPort + '/' + session.calleePort + ', active=' + sessions.size);
  return session;
}

const sweeper = setInterval(() => {
  const now = Date.now();
  for (const session of Array.from(sessions.values())) {
    if (now - session.lastActivity > config.sessionIdleMs) {
      closeSession(session, 'idle');
    } else if (now - session.createdAt > config.sessionMaxAgeMs) {
      closeSession(session, 'max_age');
    }
  }
}, 5000);
if (sweeper.unref) sweeper.unref();

function closeAllSessions() {
  for (const session of Array.from(sessions.values())) {
    closeSession(session, 'shutdown');
  }
}

// ---------------------------------------------------------------------------
// HTTP routing
// ---------------------------------------------------------------------------

async function handleRequest(req, res) {
  const url = req.url || '/';
  const pathname = url.split('?')[0];

  if (pathname === '/health' && req.method === 'GET') {
    sendJson(res, 200, { ok: true, version: VERSION, sessions: sessions.size, proxy: !!config.supabaseUrl, rtcAuth: config.devAllowAny ? 'dev' : 'supabase' });
    return;
  }

  if (pathname.startsWith('/sb/') || pathname === '/sb') {
    proxyToSupabase(req, res);
    return;
  }

  if (pathname === '/rtc/prepare') {
    if (req.method !== 'POST') {
      sendJson(res, 405, { error: 'method_not_allowed' });
      return;
    }
    // Drain the (small, optional) JSON body so keep-alive connections stay healthy.
    try {
      await readBody(req, config.maxJsonBody);
    } catch (e) {
      sendJson(res, e.statusCode || 400, { error: 'bad_request' });
      return;
    }
    const user = await verifySupabaseToken(req.headers['authorization']);
    if (!user) {
      sendJson(res, 401, { error: 'unauthorized' });
      return;
    }
    try {
      const session = await createRelaySession();
      const host = config.publicHost || hostWithoutPort(req.headers['host']);
      sendJson(res, 200, {
        session_id: session.id,
        host,
        caller_port: session.callerPort,
        callee_port: session.calleePort,
        caller_token: session.callerToken,
        callee_token: session.calleeToken,
        codecs: ['PCMU/8000'],
        expires_in_sec: config.prepareTtlSec,
      });
    } catch (e) {
      log('rtc prepare failed: ' + (e && e.message ? e.message : 'error'));
      sendJson(res, 503, { error: 'relay_unavailable' });
    }
    return;
  }

  sendJson(res, 404, { error: 'not_found' });
}

function createServer() {
  const handler = (req, res) => {
    Promise.resolve(handleRequest(req, res)).catch(() => {
      sendJson(res, 500, { error: 'internal_error' });
    });
  };
  if (config.tlsCert && config.tlsKey) {
    const tlsOptions = {
      cert: fs.readFileSync(config.tlsCert),
      key: fs.readFileSync(config.tlsKey),
      minVersion: config.tlsMinVersion,
      ciphers: config.tlsCiphers,
    };
    return https.createServer(tlsOptions, handler);
  }
  return http.createServer(handler);
}

function start() {
  const server = createServer();
  server.on('clientError', (err, socket) => {
    try { socket.end('HTTP/1.1 400 Bad Request\r\n\r\n'); } catch (_) { /* ignore */ }
  });
  server.listen(config.port, '0.0.0.0', () => {
    const addr = server.address();
    const scheme = (config.tlsCert && config.tlsKey) ? 'https' : 'http';
    log('vynk-gateway ' + VERSION + ' listening on ' + scheme + '://0.0.0.0:' + addr.port +
      ' (proxy=' + (config.supabaseUrl ? 'on' : 'off') + ', relay ports=' + config.relayPortMin + '-' + config.relayPortMax +
      ', rtcAuth=' + (config.devAllowAny ? 'dev' : 'supabase') + ')');
    // Machine-readable line used by selftest.js
    console.log('VYNK_GATEWAY_LISTENING ' + addr.port);
  });
  const shutdown = () => {
    log('shutting down');
    closeAllSessions();
    try { server.close(); } catch (_) { /* ignore */ }
    process.exit(0);
  };
  process.on('SIGTERM', shutdown);
  process.on('SIGINT', shutdown);
  return server;
}

if (require.main === module) {
  start();
}

module.exports = { createServer, start, config };
