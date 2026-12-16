"use client";
import { Suspense, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { supabase } from "../../lib/supabase";

function LoginForm() {
  const router = useRouter();
  const reason = useSearchParams().get("reason");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState(reason === "role" ? "직원 계정으로 로그인해 주세요." : "");

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true); setErr("");
    const { error } = await supabase.auth.signInWithPassword({ email: email.trim(), password });
    setBusy(false);
    if (error) { setErr("이메일 또는 비밀번호가 맞지 않습니다."); return; }
    router.replace("/staff");
  }

  return (
    <form className="login" onSubmit={onSubmit}>
      <img src="/icon.svg" alt="" width={56} height={56} />
      <h1>이안클린 현장 보고</h1>
      <p>본사에서 받은 계정으로 로그인하세요.</p>
      {err && <div className="err" role="alert">{err}</div>}
      <label htmlFor="email">이메일</label>
      <input id="email" type="email" autoComplete="username" inputMode="email" required
             value={email} onChange={e => setEmail(e.target.value)} />
      <label htmlFor="pw">비밀번호</label>
      <input id="pw" type="password" autoComplete="current-password" required
             value={password} onChange={e => setPassword(e.target.value)} />
      <div style={{ height: 20 }} />
      <button className="btn" disabled={busy}>{busy ? "로그인 중…" : "로그인"}</button>
    </form>
  );
}

export default function LoginPage() {
  return <Suspense><LoginForm /></Suspense>;
}
