// Sends the notices waiting in imp_push_outbox to Firebase Cloud Messaging.
// The service account lives in this function's secrets (FCM_SERVICE_ACCOUNT), never in the repo.
// Postgres calls this on a schedule with the shared secret in x-push-secret.
// No imports on purpose: only fetch and WebCrypto, so the runtime has nothing to resolve.

const SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const TOKEN_URL = "https://oauth2.googleapis.com/token";

function b64url(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function pemToPkcs8(pem: string): ArrayBuffer {
  const body = pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const raw = atob(body);
  const buf = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) buf[i] = raw.charCodeAt(i);
  return buf.buffer;
}

async function accessToken(sa: { client_email: string; private_key: string }): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const enc = new TextEncoder();
  const header = b64url(enc.encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claims = b64url(enc.encode(JSON.stringify({
    iss: sa.client_email,
    scope: SCOPE,
    aud: TOKEN_URL,
    iat: now,
    exp: now + 3600,
  })));
  const input = `${header}.${claims}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToPkcs8(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(input)));
  const res = await fetch(TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${input}.${b64url(sig)}`,
    }),
  });
  const body = await res.json();
  if (!res.ok || !body.access_token) throw new Error(`oauth ${res.status}: ${JSON.stringify(body)}`);
  return body.access_token as string;
}

Deno.serve(async (req) => {
  const secret = Deno.env.get("PUSH_SECRET") ?? "";
  if (!secret || req.headers.get("x-push-secret") !== secret) return new Response("no", { status: 401 });
  const saRaw = Deno.env.get("FCM_SERVICE_ACCOUNT");
  if (!saRaw) return new Response("no key", { status: 500 });
  const sa = JSON.parse(saRaw);
  const base = Deno.env.get("SUPABASE_URL")!;
  const svc = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const rest = (path: string, init: RequestInit = {}) =>
    fetch(`${base}/rest/v1/${path}`, {
      ...init,
      headers: {
        apikey: svc,
        Authorization: `Bearer ${svc}`,
        "Content-Type": "application/json",
        ...(init.headers ?? {}),
      },
    });

  const rowsRes = await rest("imp_push_outbox?select=id,user_id,kind,title,body,data&sent_at=is.null&order=id&limit=200");
  if (!rowsRes.ok) return new Response(await rowsRes.text(), { status: 500 });
  const rows = await rowsRes.json();
  if (!Array.isArray(rows) || rows.length === 0) return Response.json({ sent: 0 });

  const token = await accessToken(sa);
  let sent = 0;
  const failed: string[] = [];

  for (const row of rows) {
    const tokRes = await rest(`imp_push_tokens?select=token&user_id=eq.${row.user_id}`);
    const toks = tokRes.ok ? await tokRes.json() : [];
    if (!Array.isArray(toks) || toks.length === 0) {
      await rest(`imp_push_outbox?id=eq.${row.id}`, {
        method: "PATCH",
        body: JSON.stringify({ sent_at: new Date().toISOString(), error: "no_device" }),
      });
      continue;
    }
    let allOk = true;
    for (const t of toks) {
      const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
        method: "POST",
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        body: JSON.stringify({
          message: {
            token: t.token,
            notification: { title: row.title ?? "Imposter", body: row.body },
            data: { ...(row.data ?? {}), kind: row.kind },
            android: { priority: "high" },
          },
        }),
      });
      if (res.ok) {
        sent++;
      } else {
        allOk = false;
        failed.push(`${res.status} ${(await res.text()).slice(0, 120)}`);
        if (res.status === 404) {
          await rest(`imp_push_tokens?token=eq.${encodeURIComponent(t.token)}`, { method: "DELETE" });
        }
      }
    }
    if (allOk) {
      await rest(`imp_push_outbox?id=eq.${row.id}`, {
        method: "PATCH",
        body: JSON.stringify({ sent_at: new Date().toISOString() }),
      });
    }
  }
  return Response.json({ sent, failed: failed.slice(0, 5) });
});
