"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { supabase, errText } from "../../lib/supabase";
import { useStaff } from "../../lib/useStaff";
import { seoulToday, hm, dateKo } from "../../lib/time";
import { JobRow, STATUS_LABEL } from "../../lib/types";

interface Forward { id: string; body: string; created_at: string }

export default function StaffHome() {
  const me = useStaff();
  const router = useRouter();
  const today = seoulToday();
  const [jobs, setJobs] = useState<JobRow[] | null>(null);
  const [notices, setNotices] = useState<{ id: string; body: string }[]>([]);
  const [forwards, setForwards] = useState<Forward[]>([]);
  const [err, setErr] = useState("");

  useEffect(() => {
    if (!me) return;
    (async () => {
      const [j, n, f] = await Promise.all([
        supabase.from("v_job_board").select("*").eq("work_date", today).order("scheduled_start"),
        supabase.from("notices").select("id, body").eq("visible_on", today).order("created_at", { ascending: false }),
        supabase.from("request_messages").select("id, body, created_at").eq("internal", true)
          .gte("created_at", new Date(Date.now() - 3 * 86400e3).toISOString())
          .order("created_at", { ascending: false }),
      ]);
      if (j.error) { setErr(errText(j.error)); return; }
      setJobs(j.data as JobRow[]);
      setNotices(n.data ?? []);
      setForwards((f.data as Forward[]) ?? []);
    })();
  }, [me, today]);

  if (!me) return <div className="center">불러오는 중…</div>;

  const list = jobs ?? [];
  const done = list.filter(j => j.status === "submitted").length;
  const next = list.find(j => j.status === "in_progress") ?? list.find(j => j.status === "scheduled");

  async function logout() {
    await supabase.auth.signOut();
    router.replace("/login");
  }

  return (
    <main className="app">
      <header className="hero">
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <small>{dateKo(today)}</small>
          <button className="logout" onClick={logout}>로그아웃</button>
        </div>
        <h1>{me.name} 님, 오늘 현장 {list.length}곳</h1>
        <div className="stats">
          <div><span>완료</span><b>{done}</b></div>
          <div><span>남은 현장</span><b>{list.length - done}</b></div>
          <div><span>본사 알림</span><b>{notices.length + forwards.length}</b></div>
        </div>
      </header>

      <section className="sec">
        {err && <div className="err" role="alert">{err}</div>}
        {forwards.map(f => (
          <div key={f.id} className="notice blue"><b>본사 전달</b> · {f.body}</div>
        ))}
        {notices.map(n => (
          <div key={n.id} className="notice"><b>본사 공지</b> · {n.body}</div>
        ))}

        <h2>오늘 일정</h2>
        {jobs === null && <div className="center">불러오는 중…</div>}
        {jobs !== null && list.length === 0 && <div className="card center">오늘 배정된 현장이 없습니다.</div>}
        {list.map(j => (
          <Link key={j.id} href={`/staff/jobs/${j.id}`} className="card job">
            <div className="row">
              <div>
                <div className="meta">{hm(j.scheduled_start)} · {j.service_type}</div>
                <h3>{j.client_name} · {j.site_name}</h3>
                <div className="meta">
                  체크리스트 {j.checks_done}/{j.checks_total} · 사진 {j.photos_before + j.photos_after}장
                </div>
              </div>
              <span className={`pill ${j.status}`}>{next?.id === j.id && j.status === "scheduled" ? "다음" : STATUS_LABEL[j.status]}</span>
            </div>
          </Link>
        ))}
      </section>

      {next && (
        <div className="dock"><div>
          <Link className="btn" href={`/staff/jobs/${next.id}`}>
            {next.status === "in_progress" ? `${next.site_name} 작업 이어서 하기` : `${next.site_name} 작업 시작`}
          </Link>
        </div></div>
      )}
    </main>
  );
}
