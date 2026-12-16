// 로컬 개발용 Supabase 대체 서버 (Docker 없이 화면을 시험하기 위한 것. 운영에는 쓰지 않는다)
//   /rest/v1/*    → PostgREST 로 그대로 전달 (Supabase 와 같은 구성. RLS 가 그대로 적용됨)
//   /auth/v1/*    → 이메일·비밀번호 로그인, 토큰 갱신 (auth.users 의 bcrypt 비밀번호 확인)
//   /storage/v1/* → 사진 업로드·서명 URL·삭제. 권한은 storage.objects 의 RLS 정책으로 판정
import http from "node:http";
import crypto from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";
import pg from "pg";

const PORT = Number(process.env.PORT ?? 54321);
const PGRST = process.env.PGRST_URL ?? "http://127.0.0.1:3000";
const SECRET = process.env.JWT_SECRET ?? "local-dev-secret-at-least-32-characters-long";
const STORE = process.env.STORAGE_DIR ?? path.resolve(".storage");
const db = new pg.Pool({ connectionString: process.env.DATABASE_URL });

// ───────── JWT (HS256) ─────────
const b64u = b => Buffer.from(b).toString("base64url");
export function sign(payload, ttl = 3600) {
  const now = Math.floor(Date.now() / 1000);
  const body = { iat: now, exp: now + ttl, ...payload };
  const data = `${b64u(JSON.stringify({ alg: "HS256", typ: "JWT" }))}.${b64u(JSON.stringify(body))}`;
  return `${data}.${crypto.createHmac("sha256", SECRET).update(data).digest("base64url")}`;
}
function verify(token) {
  const [h, p, s] = String(token ?? "").split(".");
  if (!s) return null;
  const want = crypto.createHmac("sha256", SECRET).update(`${h}.${p}`).digest("base64url");
  if (want.length !== s.length || !crypto.timingSafeEqual(Buffer.from(want), Buffer.from(s))) return null;
  const claims = JSON.parse(Buffer.from(p, "base64url").toString());
  return claims.exp > Date.now() / 1000 ? claims : null;
}
// 항상 같은 값이 나오도록 발급 시각을 고정한다 (.env.local 에 한 번만 넣으면 됨)
export const ANON_KEY = sign({ role: "anon", iss: "local", iat: 1700000000, exp: 2000000000 });
const bearer = req => verify((req.headers.authorization ?? "").replace(/^Bearer /i, ""));

// ───────── 공통 ─────────
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
  "access-control-allow-headers": "authorization,apikey,content-type,x-client-info,prefer,range,accept-profile,content-profile,x-upsert,cache-control,x-supabase-api-version",
  "access-control-expose-headers": "content-range,content-location",
};
const send = (res, code, body, headers = {}) => {
  res.writeHead(code, { ...CORS, "content-type": "application/json", ...headers });
  res.end(body === undefined ? "" : typeof body === "string" || Buffer.isBuffer(body) ? body : JSON.stringify(body));
};
const readBody = req => new Promise((ok, no) => {
  const chunks = []; req.on("data", c => chunks.push(c)); req.on("end", () => ok(Buffer.concat(chunks))); req.on("error", no);
});

// 사용자 권한으로 SQL 실행 (RLS 적용)
async function asUser(claims, sql, params) {
  const c = await db.connect();
  try {
    await c.query("begin");
    await c.query(`set local role ${claims?.role === "authenticated" ? "authenticated" : "anon"}`);
    await c.query("select set_config('request.jwt.claims', $1, true)", [JSON.stringify(claims ?? {})]);
    const r = await c.query(sql, params);
    await c.query("commit");
    return r;
  } catch (e) {
    await c.query("rollback").catch(() => {});
    throw e;
  } finally { c.release(); }
}

// ───────── Auth ─────────
const refresh = new Map();
function session(u) {
  const access_token = sign({ sub: u.id, role: "authenticated", aud: "authenticated", email: u.email });
  const refresh_token = crypto.randomBytes(24).toString("hex");
  refresh.set(refresh_token, u);
  const user = { id: u.id, aud: "authenticated", role: "authenticated", email: u.email,
                 app_metadata: { provider: "email" }, user_metadata: {}, created_at: new Date().toISOString() };
  return { access_token, token_type: "bearer", expires_in: 3600,
           expires_at: Math.floor(Date.now() / 1000) + 3600, refresh_token, user };
}
async function auth(req, res, url) {
  if (url.pathname === "/auth/v1/token" && req.method === "POST") {
    const body = JSON.parse((await readBody(req)).toString() || "{}");
    const grant = url.searchParams.get("grant_type");
    if (grant === "password") {
      const { rows } = await db.query(
        "select id, email from auth.users where email = lower($1) and encrypted_password = crypt($2, encrypted_password)",
        [body.email ?? "", body.password ?? ""]);
      if (!rows[0]) return send(res, 400, { error: "invalid_grant", error_description: "Invalid login credentials", code: "invalid_credentials", msg: "Invalid login credentials" });
      return send(res, 200, session(rows[0]));
    }
    if (grant === "refresh_token") {
      const u = refresh.get(body.refresh_token);
      if (!u) return send(res, 400, { error: "invalid_grant", code: "refresh_token_not_found", msg: "Invalid Refresh Token" });
      refresh.delete(body.refresh_token);
      return send(res, 200, session(u));
    }
    return send(res, 400, { msg: "unsupported grant_type" });
  }
  if (url.pathname === "/auth/v1/user" && req.method === "GET") {
    const c = bearer(req);
    if (!c?.sub) return send(res, 401, { msg: "invalid token", code: "bad_jwt" });
    return send(res, 200, { id: c.sub, aud: "authenticated", role: "authenticated", email: c.email, app_metadata: {}, user_metadata: {} });
  }
  if (url.pathname === "/auth/v1/logout") return send(res, 204);
  return send(res, 404, { msg: "not found" });
}

// ───────── Storage ─────────
const safe = p => { const n = path.posix.normalize(p); if (n.startsWith("..") || n.startsWith("/")) throw new Error("bad path"); return n; };
const fileOf = (bucket, name) => path.join(STORE, bucket, safe(name));
const denied = (res, e) => send(res, e?.code === "42501" ? 403 : 400,
  { statusCode: e?.code === "42501" ? "403" : "400", error: "Unauthorized", message: e?.message ?? "error" });

async function storage(req, res, url) {
  const parts = decodeURIComponent(url.pathname).replace(/^\/storage\/v1\/object\//, "").split("/");
  const claims = bearer(req);

  // 서명된 URL 로 파일 받기 (토큰 자체가 권한)
  if (parts[0] === "sign" && req.method === "GET") {
    const t = verify(url.searchParams.get("token"));
    const [bucket, ...rest] = parts.slice(1);
    if (!t || t.url !== `${bucket}/${rest.join("/")}`) return send(res, 400, { message: "invalid signature" });
    try { return send(res, 200, await fs.readFile(fileOf(bucket, rest.join("/"))), { "content-type": "image/jpeg" }); }
    catch { return send(res, 404, { message: "not found" }); }
  }
  // 서명 URL 발급: 조회 권한(RLS)이 있는 경로만
  if (parts[0] === "sign" && req.method === "POST") {
    const bucket = parts[1];
    const { paths = [], expiresIn = 3600 } = JSON.parse((await readBody(req)).toString() || "{}");
    const { rows } = await asUser(claims, "select name from storage.objects where bucket_id = $1 and name = any($2)", [bucket, paths]);
    const ok = new Set(rows.map(r => r.name));
    return send(res, 200, paths.map(p => ok.has(p)
      ? { path: p, signedURL: `/object/sign/${bucket}/${p}?token=${sign({ url: `${bucket}/${p}` }, expiresIn)}`, error: null }
      : { path: p, signedURL: null, error: "Either the object does not exist or you do not have access to it" }));
  }
  // 업로드
  if (req.method === "POST" || req.method === "PUT") {
    const [bucket, ...rest] = parts; const name = safe(rest.join("/"));
    const raw = await readBody(req);
    let bytes = raw;
    const ct = req.headers["content-type"] ?? "";
    if (ct.startsWith("multipart/form-data")) {
      const form = await new Response(raw, { headers: { "content-type": ct } }).formData();
      const file = [...form.values()].find(v => typeof v === "object");
      bytes = Buffer.from(await file.arrayBuffer());
    }
    try {
      await asUser(claims, "insert into storage.objects (bucket_id, name) values ($1, $2)", [bucket, name]);
    } catch (e) { return denied(res, e); }
    try {
      await fs.mkdir(path.dirname(fileOf(bucket, name)), { recursive: true });
      await fs.writeFile(fileOf(bucket, name), bytes);
    } catch (e) {
      // 파일 저장 실패 시 DB 기록도 되돌린다 (기록만 남고 파일이 없는 상태 방지)
      await db.query("delete from storage.objects where bucket_id = $1 and name = $2", [bucket, name]);
      throw e;
    }
    return send(res, 200, { Key: `${bucket}/${name}`, Id: crypto.randomUUID() });
  }
  // 삭제: DELETE /object/{bucket}  { prefixes: [...] }
  if (req.method === "DELETE") {
    const bucket = parts[0];
    const { prefixes = [] } = JSON.parse((await readBody(req)).toString() || "{}");
    try {
      const { rows } = await asUser(claims, "delete from storage.objects where bucket_id = $1 and name = any($2) returning name", [bucket, prefixes]);
      for (const r of rows) await fs.rm(fileOf(bucket, r.name), { force: true });
      return send(res, 200, rows.map(r => ({ name: r.name, bucket_id: bucket })));
    } catch (e) { return denied(res, e); }
  }
  return send(res, 404, { message: "not found" });
}

// ───────── REST → PostgREST ─────────
async function rest(req, res, url) {
  const headers = { ...req.headers };
  delete headers.host; delete headers.connection;
  if (!headers.authorization && headers.apikey) headers.authorization = `Bearer ${headers.apikey}`;
  const body = ["GET", "HEAD"].includes(req.method) ? undefined : await readBody(req);
  const r = await fetch(PGRST + url.pathname.replace(/^\/rest\/v1/, "") + url.search, { method: req.method, headers, body });
  const out = {};
  r.headers.forEach((v, k) => { if (!["content-encoding", "transfer-encoding", "connection"].includes(k)) out[k] = v; });
  res.writeHead(r.status, { ...out, ...CORS });
  res.end(Buffer.from(await r.arrayBuffer()));
}

http.createServer(async (req, res) => {
  const url = new URL(req.url, "http://x");
  if (req.method === "OPTIONS") return send(res, 204);
  try {
    if (url.pathname.startsWith("/rest/v1")) return await rest(req, res, url);
    if (url.pathname.startsWith("/auth/v1")) return await auth(req, res, url);
    if (url.pathname.startsWith("/storage/v1/object/")) return await storage(req, res, url);
    send(res, 404, { message: "not found" });
  } catch (e) {
    console.error(e);
    send(res, 500, { message: String(e?.message ?? e) });
  }
}).listen(PORT, () => {
  console.log(`fake supabase: http://localhost:${PORT}`);
  console.log(`NEXT_PUBLIC_SUPABASE_ANON_KEY=${ANON_KEY}`);
});
