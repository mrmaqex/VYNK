#!/usr/bin/env node
'use strict';

/*
 * VYNK gateway self-test.
 * Starts server.js as a child process on an ephemeral HTTP port, then checks:
 *   - GET /health
 *   - POST /rtc/prepare (dev auth), response shape and ports
 *   - auth rejection when dev mode is off
 *   - UDP PING -> PONG on both relay ports
 *   - UDP relay both directions (caller <-> callee)
 *   - oversized datagrams are dropped
 * Exits 0 on success, 1 on failure.
 */

const { spawn } = require('child_process');
const http = require('http');
const dgram = require('dgram');
const path = require('path');

const SERVER = path.join(__dirname, 'server.js');
let failures = 0;

function pass(name) {
  console.log('PASS ' + name);
}
function fail(name, detail) {
  failures++;
  console.log('FAIL ' + name + (detail ? ' :: ' + detail : ''));
}
function check(cond, name, detail) {
  if (cond) pass(name);
  else fail(name, detail);
}

function startServer(extraEnv) {
  return new Promise((resolve, reject) => {
    const env = Object.assign({}, process.env, {
      PORT: '0',
      RELAY_PORT_MIN: '33100',
      RELAY_PORT_MAX: '33200',
      TLS_CERT: '',
      TLS_KEY: '',
    }, extraEnv || {});
    const child = spawn(process.execPath, [SERVER], { env, stdio: ['ignore', 'pipe', 'pipe'] });
    let out = '';
    let errOut = '';
    const timer = setTimeout(() => {
      try { child.kill('SIGKILL'); } catch (_) { /* ignore */ }
      reject(new Error('server start timeout: ' + errOut));
    }, 8000);
    child.stdout.on('data', (chunk) => {
      out += chunk.toString();
      const m = out.match(/VYNK_GATEWAY_LISTENING (\d+)/);
      if (m) {
        clearTimeout(timer);
        resolve({ child, port: parseInt(m[1], 10) });
      }
    });
    child.stderr.on('data', (chunk) => { errOut += chunk.toString(); });
    child.on('exit', (code) => {
      if (!/VYNK_GATEWAY_LISTENING \d+/.test(out)) {
        clearTimeout(timer);
        reject(new Error('server exited early code=' + code + ' stderr=' + errOut));
      }
    });
  });
}

function stopServer(proc) {
  return new Promise((resolve) => {
    if (!proc || !proc.child || proc.child.exitCode !== null) {
      resolve();
      return;
    }
    proc.child.once('exit', () => resolve());
    try { proc.child.kill('SIGTERM'); } catch (_) { resolve(); }
    setTimeout(() => {
      try { proc.child.kill('SIGKILL'); } catch (_) { /* ignore */ }
      resolve();
    }, 1500);
  });
}

function httpRequest(port, method, reqPath, headers, body) {
  return new Promise((resolve, reject) => {
    const data = body ? Buffer.from(body) : null;
    const req = http.request({
      host: '127.0.0.1',
      port,
      method,
      path: reqPath,
      headers: Object.assign({ host: 'gateway.test:8787' }, headers || {}, data ? { 'content-type': 'application/json', 'content-length': data.length } : {}),
    }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        let json = null;
        try { json = JSON.parse(text); } catch (_) { /* not json */ }
        resolve({ status: res.statusCode, text, json });
      });
    });
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('http timeout')));
    req.setTimeout(5000);
    if (data) req.write(data);
    req.end();
  });
}

function makeUdpSocket() {
  return new Promise((resolve, reject) => {
    const socket = dgram.createSocket('udp4');
    socket.once('error', reject);
    socket.bind(0, '127.0.0.1', () => {
      socket.removeListener('error', reject);
      socket.on('error', () => {});
      resolve(socket);
    });
  });
}

function nextDatagram(socket, timeoutMs) {
  return new Promise((resolve) => {
    let done = false;
    const timer = setTimeout(() => {
      if (done) return;
      done = true;
      socket.removeListener('message', onMsg);
      resolve(null);
    }, timeoutMs);
    function onMsg(msg, rinfo) {
      if (done) return;
      done = true;
      clearTimeout(timer);
      socket.removeListener('message', onMsg);
      resolve({ msg, rinfo });
    }
    socket.on('message', onMsg);
  });
}

function send(socket, text, port) {
  return new Promise((resolve) => {
    socket.send(Buffer.from(text), port, '127.0.0.1', () => resolve());
  });
}

async function main() {
  // --- Instance 1: dev auth allowed ---
  let proc = null;
  let proc2 = null;
  const sockets = [];
  try {
    proc = await startServer({ RTC_DEV_ALLOW_ANY: '1' });
    const port = proc.port;

    const health = await httpRequest(port, 'GET', '/health');
    check(health.status === 200 && health.json && health.json.ok === true && health.json.sessions === 0, 'GET /health', health.text);

    const notFound = await httpRequest(port, 'GET', '/nope');
    check(notFound.status === 404, 'unknown path returns 404', 'status=' + notFound.status);

    const getPrepare = await httpRequest(port, 'GET', '/rtc/prepare');
    check(getPrepare.status === 405, 'GET /rtc/prepare is rejected (405)', 'status=' + getPrepare.status);

    const prep = await httpRequest(port, 'POST', '/rtc/prepare', { authorization: 'Bearer dev-token' }, '{}');
    const r = prep.json || {};
    check(prep.status === 200, 'POST /rtc/prepare returns 200', prep.text);
    check(typeof r.session_id === 'string' && r.session_id.length >= 8, 'prepare: session_id present', JSON.stringify(r));
    check(r.host === 'gateway.test', 'prepare: host comes from Host header without port', 'host=' + r.host);
    check(Number.isInteger(r.caller_port) && r.caller_port >= 33100 && r.caller_port <= 33200, 'prepare: caller_port in relay range', String(r.caller_port));
    check(Number.isInteger(r.callee_port) && r.callee_port >= 33100 && r.callee_port <= 33200, 'prepare: callee_port in relay range', String(r.callee_port));
    check(r.caller_port !== r.callee_port, 'prepare: caller_port != callee_port', '');
    check(typeof r.caller_token === 'string' && r.caller_token.length >= 16 && r.caller_token !== r.callee_token, 'prepare: distinct tokens', '');
    check(Array.isArray(r.codecs) && r.codecs.length === 1 && r.codecs[0] === 'PCMU/8000', 'prepare: codecs = PCMU/8000', JSON.stringify(r.codecs));
    check(r.expires_in_sec === 120, 'prepare: expires_in_sec = 120', String(r.expires_in_sec));

    const health2 = await httpRequest(port, 'GET', '/health');
    check(health2.json && health2.json.sessions === 1, '/health shows 1 active session', health2.text);

    // --- UDP relay ---
    const a = await makeUdpSocket();
    const b = await makeUdpSocket();
    sockets.push(a, b);
    const aPort = a.address().port;
    const bPort = b.address().port;
    check(aPort !== bPort, 'UDP sockets bound on distinct ephemeral ports', aPort + '/' + bPort);

    // PING -> PONG on caller port (also teaches the relay A's address)
    let wait = nextDatagram(a, 1500);
    await send(a, 'PING ' + r.caller_token, r.caller_port);
    let got = await wait;
    check(got !== null && got.msg.toString() === 'PONG', 'UDP PING -> PONG on caller_port', got ? got.msg.toString() : 'no reply');

    // PING -> PONG on callee port (teaches the relay B's address)
    wait = nextDatagram(b, 1500);
    await send(b, 'PING ' + r.callee_token, r.callee_port);
    got = await wait;
    check(got !== null && got.msg.toString() === 'PONG', 'UDP PING -> PONG on callee_port', got ? got.msg.toString() : 'no reply');

    // A -> caller_port -> forwarded to B
    wait = nextDatagram(b, 1500);
    await send(a, 'hello-from-A', r.caller_port);
    got = await wait;
    check(got !== null && got.msg.toString() === 'hello-from-A', 'relay A -> caller_port -> B', got ? got.msg.toString() : 'no datagram');

    // B -> callee_port -> forwarded to A
    wait = nextDatagram(a, 1500);
    await send(b, 'hello-from-B', r.callee_port);
    got = await wait;
    check(got !== null && got.msg.toString() === 'hello-from-B', 'relay B -> callee_port -> A', got ? got.msg.toString() : 'no datagram');

    // A PING on caller port must not leak to B; B must not receive anything
    const leak = nextDatagram(b, 500);
    await send(a, 'PING again', r.caller_port);
    got = await leak;
    check(got === null, 'PING is answered locally and not relayed', got ? got.msg.toString() : '');

    // Oversized datagram (> 1500 bytes) is dropped
    const big = 'X'.repeat(1501);
    wait = nextDatagram(b, 600);
    await send(a, big, r.caller_port);
    got = await wait;
    check(got === null, 'datagram > 1500 bytes is dropped', got ? ('len=' + got.msg.length) : '');

    // A second prepare call gets a different port pair
    const prep2 = await httpRequest(port, 'POST', '/rtc/prepare', { authorization: 'Bearer dev-token' }, '{}');
    const r2 = prep2.json || {};
    check(prep2.status === 200 && r2.session_id !== r.session_id && r2.caller_port !== r.caller_port && r2.callee_port !== r.callee_port,
      'second prepare allocates a separate session and ports', JSON.stringify(r2));
    const health3 = await httpRequest(port, 'GET', '/health');
    check(health3.json && health3.json.sessions === 2, '/health shows 2 active sessions', health3.text);

    // --- Proxy is off without SUPABASE_URL ---
    const proxyOff = await httpRequest(port, 'GET', '/sb/rest/v1/');
    check(proxyOff.status === 503 && proxyOff.json && proxyOff.json.error === 'proxy_not_configured', 'proxy returns 503 when SUPABASE_URL is not set', proxyOff.text);

    await stopServer(proc);
    proc = null;
    pass('server stopped on SIGTERM');

    // --- Instance 2: dev mode off, no Supabase configured -> prepare must be 401 ---
    proc2 = await startServer({ RTC_DEV_ALLOW_ANY: '' });
    const unauth = await httpRequest(proc2.port, 'POST', '/rtc/prepare', { authorization: 'Bearer whatever' }, '{}');
    check(unauth.status === 401, 'prepare without valid Supabase token returns 401', 'status=' + unauth.status);
    const unauth2 = await httpRequest(proc2.port, 'POST', '/rtc/prepare', {}, '{}');
    check(unauth2.status === 401, 'prepare without Authorization header returns 401', 'status=' + unauth2.status);
    await stopServer(proc2);
    proc2 = null;
  } catch (e) {
    fail('unexpected error', e && e.stack ? e.stack : String(e));
  } finally {
    for (const s of sockets) {
      try { s.close(); } catch (_) { /* ignore */ }
    }
    await stopServer(proc);
    await stopServer(proc2);
  }

  console.log(failures === 0 ? 'ALL GATEWAY TESTS PASSED' : ('GATEWAY TESTS FAILED: ' + failures));
  process.exit(failures === 0 ? 0 : 1);
}

main();
