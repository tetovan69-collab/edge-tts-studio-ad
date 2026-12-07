/**
 * Edge TTS Studio — Vercel Serverless Proxy (/api/tts)
 * Bridges browser CORS / restricted WebSocket headers (`Origin`, `User-Agent`, `Cookie`)
 * to Microsoft Edge Neural TTS WebSocket endpoints with clock-skew sync & failover.
 * Zero external dependencies — built purely on Node.js `https` and `crypto`.
 */
'use strict';

const https = require('https');
const crypto = require('crypto');

const TRUSTED_CLIENT_TOKEN = '6A5AA1D4EAFF4E9FB37E23D68491D6F4';
const CHROMIUM_FULL_VERSION = '143.0.3650.75';
const SEC_MS_GEC_VERSION = `1-${CHROMIUM_FULL_VERSION}`;
const WIN_EPOCH_SECONDS = 11644473600;

const EDGE_ENDPOINTS = [
  {
    name: 'bing',
    host: 'speech.platform.bing.com',
    basePath: '/consumer/speech/synthesize/readaloud/edge/v1',
    tokenParam: 'TrustedClientToken'
  },
  {
    name: 'msedgeservices',
    host: 'api.msedgeservices.com',
    basePath: '/tts/cognitiveservices/websocket/v1',
    tokenParam: 'Ocp-Apim-Subscription-Key'
  }
];

const USER_AGENT =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0';
const ORIGIN_HEADER = 'chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold';

const VOICE_REGEX = /^[a-z]{2,3}-[A-Z]{2,}-[A-Za-z0-9-]+Neural$/;
const MAX_TEXT_CHARS = 6000;

let clockSkewSeconds = 0;
let clockSyncedOnce = false;
let preferredEndpointIndex = 0;

function setCorsHeaders(res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, HEAD, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept');
  res.setHeader('Cache-Control', 'no-store');
}

function randomHex32() {
  return crypto.randomBytes(16).toString('hex');
}

function randomMuid() {
  return crypto.randomBytes(16).toString('hex').toUpperCase();
}

function generateSecMsGec(nowMs = Date.now()) {
  const adjustedUnixSeconds = Math.floor(nowMs / 1000) + clockSkewSeconds;
  let ticks = adjustedUnixSeconds + WIN_EPOCH_SECONDS;
  ticks -= ticks % 300;
  const fileTimeTicks = BigInt(ticks) * 10000000n;
  const strToHash = `${fileTimeTicks.toString()}${TRUSTED_CLIENT_TOKEN}`;
  return crypto.createHash('sha256').update(strToHash, 'ascii').digest('hex').toUpperCase();
}

function edgeTimestamp(nowMs = Date.now()) {
  const d = new Date(nowMs + clockSkewSeconds * 1000);
  const days = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  const pad = (n) => String(n).padStart(2, '0');
  return `${days[d.getUTCDay()]} ${months[d.getUTCMonth()]} ${pad(d.getUTCDate())} ${d.getUTCFullYear()} ${pad(d.getUTCHours())}:${pad(d.getUTCMinutes())}:${pad(d.getUTCSeconds())} GMT+0000 (Coordinated Universal Time)`;
}

function escapeXml(text) {
  let out = '';
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    const code = ch.charCodeAt(0);
    if (ch === '&') out += '&amp;';
    else if (ch === '<') out += '&lt;';
    else if (ch === '>') out += '&gt;';
    else if (ch === '"') out += '&quot;';
    else if (ch === "'") out += '&apos;';
    else if (code <= 0x08 || code === 0x0b || code === 0x0c || (code >= 0x0e && code <= 0x1f)) {
      out += ' ';
    } else {
      out += ch;
    }
  }
  return out;
}

function normalizeRate(rawRate, rawRatePercent) {
  if (typeof rawRatePercent === 'number' && Number.isFinite(rawRatePercent)) {
    const clamped = Math.max(-60, Math.min(100, Math.round(rawRatePercent)));
    return `${clamped >= 0 ? '+' : ''}${clamped}%`;
  }
  if (typeof rawRate === 'string') {
    const m = rawRate.trim().match(/^([+-]?\d{1,3})%$/);
    if (m) {
      const clamped = Math.max(-60, Math.min(100, parseInt(m[1], 10)));
      return `${clamped >= 0 ? '+' : ''}${clamped}%`;
    }
  }
  return '+0%';
}

function inferVoiceFromLanguage(language) {
  if (language === 'ar') return 'ar-EG-SalmaNeural';
  return 'en-US-AriaNeural';
}

function parseAndValidateInput(payload) {
  const text = typeof payload?.text === 'string' ? payload.text.trim() : '';
  if (!text) {
    return { error: 'Missing or empty "text" parameter.' };
  }
  if (text.length > MAX_TEXT_CHARS) {
    return { error: `Text exceeds max limit of ${MAX_TEXT_CHARS} characters per request.` };
  }

  const language = payload?.language === 'ar' || /[\u0600-\u06FF]/.test(text) ? 'ar' : 'en';
  const requestedVoice = typeof payload?.voice === 'string' ? payload.voice.trim() : '';
  const voice = requestedVoice || inferVoiceFromLanguage(language);
  if (!VOICE_REGEX.test(voice)) {
    return { error: 'Invalid Edge Neural voice identifier.' };
  }

  const rateStr = normalizeRate(payload?.rate, payload?.ratePercent);
  const voiceLocaleMatch = voice.match(/^([a-z]{2,3}-[A-Z]{2,})-/);
  const ssmlLang = voiceLocaleMatch ? voiceLocaleMatch[1] : language === 'ar' ? 'ar-SA' : 'en-US';

  return { text, voice, rateStr, pitchStr: '+0Hz', ssmlLang };
}

function buildSsml({ text, voice, rateStr, pitchStr, ssmlLang }) {
  const escaped = escapeXml(text);
  return (
    `<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='${ssmlLang}'>` +
    `<voice name='${voice}'><prosody pitch='${pitchStr}' rate='${rateStr}' volume='+0%'>${escaped}</prosody></voice>` +
    `</speak>`
  );
}

function syncServerClock(force = false) {
  if (clockSyncedOnce && !force) return Promise.resolve(clockSkewSeconds);
  const hosts = ['www.bing.com', 'speech.platform.bing.com', 'api.msedgeservices.com'];
  return (async () => {
    for (const host of hosts) {
      try {
        const dateHeader = await new Promise((resolve) => {
          const req = https.request(
            {
              hostname: host,
              port: 443,
              path: '/',
              method: 'HEAD',
              headers: { 'User-Agent': USER_AGENT },
              timeout: 3500
            },
            (res) => {
              res.resume();
              resolve(res.headers.date || null);
            }
          );
          req.on('error', () => resolve(null));
          req.on('timeout', () => {
            req.destroy();
            resolve(null);
          });
          req.end();
        });
        if (dateHeader) {
          const parsedMs = Date.parse(dateHeader);
          if (Number.isFinite(parsedMs)) {
            clockSkewSeconds = Math.floor(parsedMs / 1000) - Math.floor(Date.now() / 1000);
            clockSyncedOnce = true;
            return clockSkewSeconds;
          }
        }
      } catch (_) {
        // try next host
      }
    }
    return clockSkewSeconds;
  })();
}

// Encode a masked client WebSocket frame (RFC 6455)
function encodeClientWsFrame(opcode, payloadBuffer) {
  const payload = Buffer.isBuffer(payloadBuffer) ? payloadBuffer : Buffer.from(payloadBuffer, 'utf8');
  const len = payload.length;
  const maskKey = crypto.randomBytes(4);

  let headerLen = 2;
  if (len >= 126 && len <= 65535) headerLen += 2;
  else if (len > 65535) headerLen += 8;

  const frame = Buffer.allocUnsafe(headerLen + 4 + len);
  frame[0] = 0x80 | (opcode & 0x0f); // FIN + opcode

  let offset = 2;
  if (len < 126) {
    frame[1] = 0x80 | len;
  } else if (len <= 65535) {
    frame[1] = 0x80 | 126;
    frame.writeUInt16BE(len, 2);
    offset = 4;
  } else {
    frame[1] = 0x80 | 127;
    frame.writeBigUInt64BE(BigInt(len), 2);
    offset = 10;
  }

  maskKey.copy(frame, offset);
  offset += 4;
  for (let i = 0; i < len; i++) {
    frame[offset + i] = payload[i] ^ maskKey[i & 3];
  }
  return frame;
}

function extractBinaryAudioChunk(binaryBuf) {
  if (!binaryBuf || binaryBuf.length < 2) return null;
  const headerLen = binaryBuf.readUInt16BE(0);
  const bodyStart = 2 + headerLen;
  if (headerLen <= 0 || bodyStart > binaryBuf.length) return null;
  const headerStr = binaryBuf.subarray(2, bodyStart).toString('utf8');
  if (!headerStr.includes('Path:audio')) return null;
  return binaryBuf.subarray(bodyStart);
}

function synthesizeViaEdgeEndpoint(params, endpointIndex, timeoutMs = 18000) {
  const endpoint = EDGE_ENDPOINTS[endpointIndex];
  const connectionId = randomHex32();
  const secMsGec = generateSecMsGec();
  const wsPath =
    `${endpoint.basePath}?${endpoint.tokenParam}=${TRUSTED_CLIENT_TOKEN}` +
    `&ConnectionId=${connectionId}&Sec-MS-GEC=${secMsGec}&Sec-MS-GEC-Version=${SEC_MS_GEC_VERSION}`;

  const wsKey = crypto.randomBytes(16).toString('base64');
  const expectedAccept = crypto
    .createHash('sha256')
    .digest ? crypto
    .createHash('sha1')
    .update(wsKey + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11')
    .digest('base64') : '';

  return new Promise((resolve, reject) => {
    let settled = false;
    let socket = null;
    const audioChunks = [];
    let rxBuffer = Buffer.alloc(0);
    let fragOpcode = null;
    let fragBuffers = [];

    const finish = (err) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      if (socket && !socket.destroyed) {
        try {
          socket.write(encodeClientWsFrame(0x8, Buffer.alloc(0)));
        } catch (_) {}
        try {
          socket.destroy();
        } catch (_) {}
      }
      if (err) {
        reject(err);
      } else {
        const merged = Buffer.concat(audioChunks);
        if (merged.length === 0) {
          reject(new Error('Edge TTS returned empty audio stream'));
        } else {
          resolve(merged);
        }
      }
    };

    const timer = setTimeout(() => {
      finish(new Error('Edge TTS WebSocket timeout'));
    }, timeoutMs);

    const req = https.request({
      hostname: endpoint.host,
      port: 443,
      path: wsPath,
      method: 'GET',
      headers: {
        Host: endpoint.host,
        Upgrade: 'websocket',
        Connection: 'Upgrade',
        'Sec-WebSocket-Key': wsKey,
        'Sec-WebSocket-Version': '13',
        Pragma: 'no-cache',
        'Cache-Control': 'no-cache',
        Origin: ORIGIN_HEADER,
        'Accept-Language': 'en-US,en;q=0.9',
        'User-Agent': USER_AGENT,
        Cookie: `muid=${randomMuid()};`
      }
    });

    req.on('error', (err) => finish(err));

    req.on('response', (res) => {
      res.resume();
      const err = new Error(`Edge endpoint HTTP ${res.statusCode}`);
      err.httpCode = res.statusCode;
      finish(err);
    });

    req.on('upgrade', (res, sock, head) => {
      socket = sock;
      const acceptHeader = res.headers['sec-websocket-accept'];
      if (expectedAccept && acceptHeader !== expectedAccept) {
        finish(new Error('Invalid WebSocket Sec-WebSocket-Accept'));
        return;
      }

      if (head && head.length > 0) {
        rxBuffer = Buffer.concat([rxBuffer, head]);
      }

      const ts = edgeTimestamp();
      const configMessage =
        `X-Timestamp:${ts}\r\n` +
        `Content-Type:application/json; charset=utf-8\r\n` +
        `Path:speech.config\r\n\r\n` +
        `{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}`;

      const requestId = randomHex32();
      const ssml = buildSsml(params);
      const ssmlMessage =
        `X-RequestId:${requestId}\r\n` +
        `Content-Type:application/ssml+xml\r\n` +
        `X-Timestamp:${ts}\r\n` +
        `Path:ssml\r\n\r\n` +
        ssml;

      sock.write(encodeClientWsFrame(0x1, Buffer.from(configMessage, 'utf8')));
      sock.write(encodeClientWsFrame(0x1, Buffer.from(ssmlMessage, 'utf8')));

      const handleCompleteMessage = (opcode, payload) => {
        if (opcode === 0x1) {
          const text = payload.toString('utf8');
          if (text.includes('Path:turn.end')) {
            finish(null);
          }
        } else if (opcode === 0x2) {
          const audioSlice = extractBinaryAudioChunk(payload);
          if (audioSlice && audioSlice.length > 0) {
            audioChunks.push(audioSlice);
          }
        } else if (opcode === 0x8) {
          if (audioChunks.length > 0) finish(null);
          else finish(new Error('Edge WebSocket closed before audio finished'));
        } else if (opcode === 0x9) {
          try {
            sock.write(encodeClientWsFrame(0xA, payload));
          } catch (_) {}
        }
      };

      const drainFrames = () => {
        while (rxBuffer.length >= 2) {
          const b0 = rxBuffer[0];
          const b1 = rxBuffer[1];
          const fin = (b0 & 0x80) !== 0;
          const opcode = b0 & 0x0f;
          const masked = (b1 & 0x80) !== 0;
          let payloadLen = b1 & 0x7f;
          let offset = 2;

          if (payloadLen === 126) {
            if (rxBuffer.length < 4) return;
            payloadLen = rxBuffer.readUInt16BE(2);
            offset = 4;
          } else if (payloadLen === 127) {
            if (rxBuffer.length < 10) return;
            const bigLen = rxBuffer.readBigUInt64BE(2);
            if (bigLen > 16777216n) {
              finish(new Error('Edge WebSocket frame too large'));
              return;
            }
            payloadLen = Number(bigLen);
            offset = 10;
          }

          const maskBytes = masked ? 4 : 0;
          if (rxBuffer.length < offset + maskBytes + payloadLen) return;

          let payload = rxBuffer.subarray(offset + maskBytes, offset + maskBytes + payloadLen);
          if (masked) {
            const mask = rxBuffer.subarray(offset, offset + 4);
            const unmasked = Buffer.allocUnsafe(payloadLen);
            for (let i = 0; i < payloadLen; i++) unmasked[i] = payload[i] ^ mask[i & 3];
            payload = unmasked;
          } else {
            payload = Buffer.from(payload);
          }

          rxBuffer = rxBuffer.subarray(offset + maskBytes + payloadLen);

          // Control frames can be interleaved even inside fragmented data frames
          if (opcode >= 0x8) {
            handleCompleteMessage(opcode, payload);
            if (settled) return;
            continue;
          }

          if (opcode !== 0x0) {
            if (fin) {
              handleCompleteMessage(opcode, payload);
            } else {
              fragOpcode = opcode;
              fragBuffers = [payload];
            }
          } else if (fragOpcode !== null) {
            fragBuffers.push(payload);
            if (fin) {
              const combined = Buffer.concat(fragBuffers);
              const doneOpcode = fragOpcode;
              fragOpcode = null;
              fragBuffers = [];
              handleCompleteMessage(doneOpcode, combined);
            }
          }

          if (settled) return;
        }
      };

      sock.on('data', (chunk) => {
        rxBuffer = Buffer.concat([rxBuffer, chunk]);
        drainFrames();
      });

      sock.on('error', (err) => finish(err));
      sock.on('close', () => {
        if (!settled) {
          if (audioChunks.length > 0) finish(null);
          else finish(new Error('Edge WebSocket closed unexpectedly'));
        }
      });

      drainFrames();
    });

    req.end();
  });
}

async function synthesizeEdgeAudioBuffer(params) {
  if (!clockSyncedOnce) {
    await syncServerClock(false);
  }
  const firstIdx = preferredEndpointIndex;
  const secondIdx = firstIdx === 0 ? 1 : 0;

  try {
    return await synthesizeViaEdgeEndpoint(params, firstIdx);
  } catch (firstErr) {
    if (firstErr && firstErr.httpCode === 403) {
      await syncServerClock(true);
    }
    const buf = await synthesizeViaEdgeEndpoint(params, secondIdx);
    preferredEndpointIndex = secondIdx;
    return buf;
  }
}

async function readJsonBody(req) {
  if (req.body && typeof req.body === 'object' && !Buffer.isBuffer(req.body)) {
    return req.body;
  }
  if (typeof req.body === 'string') {
    return JSON.parse(req.body);
  }
  const chunks = [];
  let total = 0;
  for await (const chunk of req) {
    total += chunk.length;
    if (total > 128 * 1024) {
      throw new Error('Request payload too large');
    }
    chunks.push(chunk);
  }
  const raw = Buffer.concat(chunks).toString('utf8').trim();
  return raw ? JSON.parse(raw) : {};
}

async function handler(req, res) {
  setCorsHeaders(res);

  if (req.method === 'OPTIONS') {
    res.statusCode = 204;
    res.end();
    return;
  }

  if (req.method === 'HEAD') {
    res.statusCode = 200;
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.end();
    return;
  }

  try {
    let payload;
    if (req.method === 'GET') {
      const urlObj = new URL(req.url, 'http://localhost');
      const textParam = urlObj.searchParams.get('text');
      if (!textParam) {
        res.statusCode = 200;
        res.setHeader('Content-Type', 'application/json; charset=utf-8');
        res.end(
          JSON.stringify({
            ok: true,
            service: 'edge-tts-vercel-proxy',
            endpoints: EDGE_ENDPOINTS.map((e) => e.name)
          })
        );
        return;
      }
      payload = {
        text: textParam,
        voice: urlObj.searchParams.get('voice') || '',
        rate: urlObj.searchParams.get('rate') || undefined,
        ratePercent: urlObj.searchParams.has('ratePercent')
          ? Number(urlObj.searchParams.get('ratePercent'))
          : undefined,
        language: urlObj.searchParams.get('language') || ''
      };
    } else if (req.method === 'POST') {
      payload = await readJsonBody(req);
    } else {
      res.statusCode = 405;
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      res.end(JSON.stringify({ error: 'Method not allowed' }));
      return;
    }

    const validated = parseAndValidateInput(payload);
    if (validated.error) {
      res.statusCode = 400;
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      res.end(JSON.stringify({ error: validated.error }));
      return;
    }

    const audioBuffer = await synthesizeEdgeAudioBuffer(validated);
    res.statusCode = 200;
    res.setHeader('Content-Type', 'audio/mpeg');
    res.setHeader('Content-Length', String(audioBuffer.length));
    res.setHeader('X-Edge-Voice', validated.voice);
    res.end(audioBuffer);
  } catch (err) {
    res.statusCode = 502;
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.end(
      JSON.stringify({
        error: err && err.message ? err.message : 'Edge TTS upstream synthesis failed'
      })
    );
  }
}

handler.config = { maxDuration: 30 };
handler._internals = {
  generateSecMsGec,
  parseAndValidateInput,
  buildSsml,
  escapeXml,
  normalizeRate,
  encodeClientWsFrame,
  extractBinaryAudioChunk
};

module.exports = handler;
