/**
 * Edge TTS Studio — Remote Status & Maintenance Endpoint (/api/status)
 * Reads { maintenance, message, link } from process.env.GLOBAL_CONFIG or
 * process.env.EDGE_CONFIG (supports @vercel/global-config, @vercel/edge-config,
 * direct JSON URLs, Vercel Edge Config connection strings, or inline JSON).
 * Always returns HTTP 200 JSON with `maintenance: false` by default.
 */
'use strict';

const http = require('http');
const https = require('https');

const DEFAULT_STATUS = Object.freeze({
  maintenance: false,
  message: '',
  link: ''
});

function setResponseHeaders(res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, HEAD, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept');
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, max-age=0');
  res.setHeader('Pragma', 'no-cache');
}

function sanitizeLink(rawLink) {
  if (typeof rawLink !== 'string') return '';
  const trimmed = rawLink.trim();
  if (!trimmed) return '';
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
      return parsed.toString();
    }
  } catch (_) {
    // ignore malformed URLs
  }
  return '';
}

function normalizeStatusPayload(raw) {
  if (!raw || typeof raw !== 'object') {
    return { ...DEFAULT_STATUS };
  }

  const source =
    raw.items && typeof raw.items === 'object' && !Array.isArray(raw.items)
      ? raw.items
      : raw.config && typeof raw.config === 'object' && !Array.isArray(raw.config)
        ? raw.config
        : raw;

  const rawMaint = source.maintenance;
  const maintenance =
    typeof rawMaint === 'boolean'
      ? rawMaint
      : typeof rawMaint === 'string'
        ? rawMaint.trim().toLowerCase() === 'true'
        : false;

  const message = typeof source.message === 'string' ? source.message.trim() : '';
  const link = sanitizeLink(source.link);

  return {
    maintenance,
    message,
    link
  };
}

function tryOptionalPackage(pkgName) {
  try {
    return require(pkgName);
  } catch (_) {
    return null;
  }
}

async function readViaVercelClient(pkgName, connectionString) {
  const mod = tryOptionalPackage(pkgName);
  if (!mod) return null;

  try {
    const client =
      typeof mod.createClient === 'function'
        ? mod.createClient(connectionString)
        : mod;

    if (client && typeof client.getAll === 'function') {
      const all = await client.getAll();
      if (all && typeof all === 'object') return all;
    }
    if (client && typeof client.get === 'function') {
      const [maintenance, message, link] = await Promise.all([
        client.get('maintenance').catch(() => undefined),
        client.get('message').catch(() => undefined),
        client.get('link').catch(() => undefined)
      ]);
      if (maintenance !== undefined || message !== undefined || link !== undefined) {
        return { maintenance, message, link };
      }
    }
  } catch (_) {
    // Fall back to direct HTTP JSON fetch
  }
  return null;
}

function fetchJsonUrl(targetUrl, timeoutMs = 4000, redirectsLeft = 3) {
  return new Promise((resolve, reject) => {
    let parsed;
    try {
      parsed = new URL(targetUrl);
    } catch (err) {
      reject(err);
      return;
    }

    const transport = parsed.protocol === 'http:' ? http : https;
    const req = transport.request(
      parsed,
      {
        method: 'GET',
        headers: {
          Accept: 'application/json',
          'Cache-Control': 'no-cache, no-store'
        },
        timeout: timeoutMs
      },
      (res) => {
        if (
          res.statusCode >= 300 &&
          res.statusCode < 400 &&
          res.headers.location &&
          redirectsLeft > 0
        ) {
          res.resume();
          const nextUrl = new URL(res.headers.location, parsed).toString();
          fetchJsonUrl(nextUrl, timeoutMs, redirectsLeft - 1).then(resolve, reject);
          return;
        }

        const chunks = [];
        let totalBytes = 0;
        res.on('data', (chunk) => {
          totalBytes += chunk.length;
          if (totalBytes <= 256 * 1024) {
            chunks.push(chunk);
          }
        });
        res.on('end', () => {
          if (res.statusCode < 200 || res.statusCode >= 300) {
            reject(new Error(`HTTP ${res.statusCode}`));
            return;
          }
          try {
            const text = Buffer.concat(chunks).toString('utf8').trim();
            resolve(text ? JSON.parse(text) : {});
          } catch (parseErr) {
            reject(parseErr);
          }
        });
      }
    );

    req.on('error', reject);
    req.on('timeout', () => {
      req.destroy(new Error('Config fetch timeout'));
    });
    req.end();
  });
}

function buildFetchCandidates(rawUrl) {
  const candidates = [];
  try {
    const parsed = new URL(rawUrl);
    // Vercel Edge Config connection strings (https://edge-config.vercel.com/ecfg_...?token=...)
    // serve the key-value map on /items.
    if (
      parsed.hostname === 'edge-config.vercel.com' &&
      /^\/ecfg_[^/]+\/?$/.test(parsed.pathname)
    ) {
      const itemsUrl = new URL(parsed.toString());
      itemsUrl.pathname = parsed.pathname.replace(/\/$/, '') + '/items';
      candidates.push(itemsUrl.toString());
    }
  } catch (_) {
    return candidates;
  }
  candidates.push(rawUrl);
  return candidates;
}

async function resolveConfigValue(envName, rawValue) {
  if (typeof rawValue !== 'string') return null;
  const trimmed = rawValue.trim();
  if (!trimmed) return null;

  // 1. Inline JSON string directly stored in env var
  if (trimmed.startsWith('{')) {
    try {
      return JSON.parse(trimmed);
    } catch (_) {
      return null;
    }
  }

  // 2. Try official SDK if installed, then direct JSON fetch from URL
  if (/^https?:\/\//i.test(trimmed)) {
    const pkgOrder =
      envName === 'GLOBAL_CONFIG'
        ? ['@vercel/global-config', '@vercel/edge-config']
        : ['@vercel/edge-config', '@vercel/global-config'];

    for (const pkgName of pkgOrder) {
      const sdkData = await readViaVercelClient(pkgName, trimmed);
      if (sdkData) return sdkData;
    }

    const urls = buildFetchCandidates(trimmed);
    for (const url of urls) {
      try {
        const json = await fetchJsonUrl(url);
        if (json && typeof json === 'object') {
          return json;
        }
      } catch (_) {
        // try next URL candidate
      }
    }
  }

  return null;
}

async function readRemoteStatus(env = process.env) {
  const sources = [
    { name: 'GLOBAL_CONFIG', value: env.GLOBAL_CONFIG },
    { name: 'EDGE_CONFIG', value: env.EDGE_CONFIG }
  ];

  for (const src of sources) {
    if (!src.value) continue;
    const rawData = await resolveConfigValue(src.name, src.value);
    if (rawData && typeof rawData === 'object') {
      return normalizeStatusPayload(rawData);
    }
  }

  return { ...DEFAULT_STATUS };
}

async function handler(req, res) {
  setResponseHeaders(res);

  if (req.method === 'OPTIONS') {
    res.statusCode = 204;
    res.end();
    return;
  }

  if (req.method === 'HEAD') {
    res.statusCode = 200;
    res.end();
    return;
  }

  if (req.method !== 'GET') {
    res.statusCode = 405;
    res.end(JSON.stringify({ ...DEFAULT_STATUS, error: 'Method not allowed' }));
    return;
  }

  try {
    const status = await readRemoteStatus(process.env);
    res.statusCode = 200;
    res.end(JSON.stringify(status));
  } catch (_) {
    res.statusCode = 200;
    res.end(JSON.stringify({ ...DEFAULT_STATUS }));
  }
}

handler._internals = {
  DEFAULT_STATUS,
  sanitizeLink,
  normalizeStatusPayload,
  buildFetchCandidates,
  resolveConfigValue,
  readRemoteStatus
};

module.exports = handler;
