/**
 * Standalone Cloudflare Worker template for backend-only Developer Login.
 * Deploy this as a separate Worker (or merge /api/dev-login into your hub carefully)
 * so ZERO developer usernames, passwords, or hashes ever exist in the Android APK.
 *
 * Required Worker secrets (set via `wrangler secret put <NAME>` — never commit values):
 *   - DEV_USERNAME       : exact developer username (e.g. your chosen handle)
 *   - DEV_PASSWORD_SALT  : random base64 salt (generate 16+ bytes)
 *   - DEV_PASSWORD_HASH  : base64 PBKDF2-SHA256 (100,000 iterations, 32 bytes) of your ROTATED password
 *   - DEV_TOKEN_SECRET   : random 32+ byte secret used to HMAC-sign short-lived tokens
 *
 * Optional: for Google-authenticated Developer Login in Firebase, create this document
 * manually in Firebase Console -> Firestore (named DB ai-studio-android-voiceorb-0ac6c793-8d4d-41fa-89b2-4a6fde07543f):
 *   Collection: developers
 *   Document ID: <your Firebase Auth UID from Authentication -> Users>
 *   Fields: { role: "developer", enabled: true }
 */

const TOKEN_TTL_MS = 60 * 60 * 1000; // 1 hour
const RATE_LIMIT_WINDOW_MS = 60 * 1000;
const RATE_LIMIT_MAX_ATTEMPTS = 8;
const attemptsByIp = new Map();

function timingSafeEqualBytes(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

function base64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function bytesToBase64Url(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function hashPasswordPbkdf2(password, saltBytes) {
  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(password),
    { name: "PBKDF2" },
    false,
    ["deriveBits"]
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt: saltBytes, iterations: 100000, hash: "SHA-256" },
    keyMaterial,
    256
  );
  return new Uint8Array(bits);
}

async function signSessionToken(payloadObj, secret) {
  const body = bytesToBase64Url(new TextEncoder().encode(JSON.stringify(payloadObj)));
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(body));
  return `${body}.${bytesToBase64Url(new Uint8Array(sig))}`;
}

function isRateLimited(ip) {
  const now = Date.now();
  const entry = attemptsByIp.get(ip) || { count: 0, resetAt: now + RATE_LIMIT_WINDOW_MS };
  if (now > entry.resetAt) {
    entry.count = 0;
    entry.resetAt = now + RATE_LIMIT_WINDOW_MS;
  }
  entry.count += 1;
  attemptsByIp.set(ip, entry);
  return entry.count > RATE_LIMIT_MAX_ATTEMPTS;
}

function jsonResponse(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== "/api/dev-login") {
      return jsonResponse({ ok: false, message: "Not found" }, 404);
    }
    if (request.method !== "POST") {
      return jsonResponse({ ok: false, message: "Method not allowed" }, 405);
    }
    if (
      !env.DEV_USERNAME ||
      !env.DEV_PASSWORD_SALT ||
      !env.DEV_PASSWORD_HASH ||
      !env.DEV_TOKEN_SECRET
    ) {
      return jsonResponse({ ok: false, message: "Developer login not configured" }, 501);
    }

    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    if (isRateLimited(clientIp)) {
      return jsonResponse({ ok: false, message: "Too many attempts" }, 429);
    }

    let body;
    try {
      body = await request.json();
    } catch {
      return jsonResponse({ ok: false, message: "Invalid JSON" }, 400);
    }

    const username = typeof body.username === "string" ? body.username.trim() : "";
    const password = typeof body.password === "string" ? body.password : "";
    if (!username || !password) {
      return jsonResponse({ ok: false, message: "Invalid developer credentials" }, 401);
    }

    const expectedUserBytes = new TextEncoder().encode(env.DEV_USERNAME);
    const providedUserBytes = new TextEncoder().encode(username);
    const userOk = timingSafeEqualBytes(providedUserBytes, expectedUserBytes);

    const saltBytes = base64ToBytes(env.DEV_PASSWORD_SALT);
    const expectedHash = base64ToBytes(env.DEV_PASSWORD_HASH);
    const derivedHash = await hashPasswordPbkdf2(password, saltBytes);
    const passOk = timingSafeEqualBytes(derivedHash, expectedHash);

    if (!userOk || !passOk) {
      return jsonResponse({ ok: false, message: "Invalid developer credentials" }, 401);
    }

    const expiresAt = Date.now() + TOKEN_TTL_MS;
    const token = await signSessionToken(
      { role: "developer", sub: "dev", exp: expiresAt },
      env.DEV_TOKEN_SECRET
    );
    return jsonResponse({
      ok: true,
      role: "developer",
      label: "Developer Session",
      token,
      expiresAt,
    });
  },
};
