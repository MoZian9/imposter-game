// A message from a player to the developer. The address it goes to is a server secret: it is never
// in the app, never in the database and never in a reply to the sender.
const SMTP_HOST = "smtp.gmail.com";
let SMTP_USER = Deno.env.get("CONTACT_SMTP_USER") ?? "";
let SMTP_PASS = Deno.env.get("CONTACT_SMTP_PASS") ?? "";
let TO = Deno.env.get("CONTACT_TO") ?? "";
const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SERVICE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const ANON = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, content-type, apikey",
  "Access-Control-Allow-Methods": "POST, OPTIONS"
};
function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS,
      "Content-Type": "application/json"
    }
  });
}
async function readReply(conn, dec) {
  let acc = "";
  const buf = new Uint8Array(8192);
  for(let i = 0; i < 12; i++){
    const n = await conn.read(buf);
    if (!n) break;
    acc += dec.decode(buf.subarray(0, n));
    if (/\r?\n\d{3} /.test("\n" + acc)) break;
  }
  return acc;
}
async function smtpSend(to, subject, body) {
  if (!SMTP_USER || !SMTP_PASS) return "no_smtp";
  const conn = await Deno.connectTls({
    hostname: SMTP_HOST,
    port: 465
  });
  const enc = new TextEncoder();
  const dec = new TextDecoder();
  const say = async (line)=>{
    await conn.write(enc.encode(line + "\r\n"));
    return await readReply(conn, dec);
  };
  try {
    await readReply(conn, dec);
    await say("EHLO imposter");
    const a1 = await say("AUTH LOGIN");
    if (!a1.startsWith("334")) return "auth_start:" + a1.slice(0, 60);
    await say(btoa(SMTP_USER));
    const a3 = await say(btoa(SMTP_PASS));
    if (!a3.startsWith("235")) return "auth:" + a3.slice(0, 120);
    const m1 = await say("MAIL FROM:<" + SMTP_USER + ">");
    if (!m1.startsWith("250")) return "mail:" + m1.slice(0, 80);
    const r1 = await say("RCPT TO:<" + to + ">");
    if (!r1.startsWith("250")) return "rcpt:" + r1.slice(0, 80);
    const d1 = await say("DATA");
    if (!d1.startsWith("354")) return "data:" + d1.slice(0, 80);
    const bytes = new TextEncoder().encode(body);
    let bin = "";
    for (const b of bytes)bin += String.fromCharCode(b);
    const payload = [
      "From: Imposter <" + SMTP_USER + ">",
      "To: <" + to + ">",
      "Subject: " + subject,
      "MIME-Version: 1.0",
      "Content-Type: text/plain; charset=UTF-8",
      "Content-Transfer-Encoding: base64",
      "",
      btoa(bin).replace(/(.{76})/g, "$1\r\n"),
      "."
    ].join("\r\n");
    const d2 = await say(payload);
    if (!d2.startsWith("250")) return "send:" + d2.slice(0, 120);
    await say("QUIT");
    return "";
  } finally{
    try {
      conn.close();
    } catch (_) {}
  }
}
Deno.serve(async (req)=>{
  if (req.method === "OPTIONS") return new Response("ok", {
    headers: CORS
  });
  if (req.method !== "POST") return json({
    error: "method"
  }, 405);
  const auth = req.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return json({
    error: "auth"
  }, 401);
  // who is asking, straight from the auth service
  const who = await fetch(SUPABASE_URL + "/auth/v1/user", {
    headers: {
      Authorization: auth,
      apikey: ANON
    }
  });
  if (!who.ok) return json({
    error: "auth"
  }, 401);
  const user = await who.json();
  const payload = await req.json().catch(()=>({}));
  // the message is stored by the same function the app could call directly, so the rules and the
  // per-player limits live in one place
  const saved = await fetch(SUPABASE_URL + "/rest/v1/rpc/imp_contact_send", {
    method: "POST",
    headers: {
      Authorization: auth,
      apikey: ANON,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      p_name: payload.name ?? "",
      p_phone: payload.phone ?? "",
      p_body: payload.body ?? ""
    })
  });
  const savedBody = await saved.text();
  if (!saved.ok) return json({
    error: "refused",
    detail: savedBody.slice(0, 200)
  }, 400);
  const row = JSON.parse(savedBody || "{}");
  // the sender address, its password and the destination live in the project vault, readable only
  // by the service role, so nothing here or in the app ever names them
  try {
    const c = await fetch(SUPABASE_URL + "/rest/v1/rpc/imp_contact_creds", {
      method: "POST",
      headers: {
        Authorization: "Bearer " + SERVICE,
        apikey: SERVICE,
        "Content-Type": "application/json"
      },
      body: "{}"
    });
    if (c.ok) {
      const k = await c.json();
      // a setting placed on the function itself always wins; the vault is only a fallback
      if (k) {
        SMTP_USER = SMTP_USER || (k.smtp_user ?? "");
        SMTP_PASS = SMTP_PASS || (k.smtp_pass ?? "");
        TO = TO || (k.contact_to ?? "");
      }
    }
  } catch (_) {}
  if (!TO || !SMTP_PASS) return json({
    error: "delivery_unavailable",
    id: row.id
  }, 503);
  const stamp = new Date().toISOString();
  // the person's own words first, under their own label, so the mail reads like a person wrote it
  const text = [
    "رسالة من تطبيق إمبوستر",
    "",
    "الرسالة:",
    String(payload.body ?? "").trim(),
    "",
    "بيانات المرسل:",
    "الاسم: " + (payload.name ?? ""),
    "الموبايل: " + (payload.phone ?? ""),
    "الحساب: " + (user.id ?? ""),
    "الوقت: " + stamp
  ].join("\n");
  const subject = "رسالة من " + String(payload.name ?? "").trim() + " في إمبوستر";
  let failure = "";
  try {
    failure = await smtpSend(TO, subject, text);
  } catch (e) {
    failure = "exception:" + String(e).slice(0, 120);
  }
  if (failure) return json({
    error: "delivery_failed",
    detail: failure,
    id: row.id
  }, 502);
  await fetch(SUPABASE_URL + "/rest/v1/imp_contact?id=eq." + row.id, {
    method: "PATCH",
    headers: {
      Authorization: "Bearer " + SERVICE,
      apikey: SERVICE,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      delivered: true,
      delivered_at: new Date().toISOString()
    })
  });
  return json({
    ok: true,
    id: row.id
  });
});
