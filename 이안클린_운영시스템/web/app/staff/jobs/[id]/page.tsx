"use client";
import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { supabase, errText, PHOTO_BUCKET } from "../../../../lib/supabase";
import { useStaff } from "../../../../lib/useStaff";
import { hm } from "../../../../lib/time";
import { compressImage } from "../../../../lib/image";
import { CheckRow, JobRow, Phase, PhotoRow, STATUS_LABEL } from "../../../../lib/types";

interface Shot { key: string; id?: string; phase: Phase; path?: string; url: string; uploading?: boolean }
interface Site { address: string | null; notes: string | null }

const uid = () =>
  typeof crypto !== "undefined" && "randomUUID" in crypto
    ? crypto.randomUUID()
    : Date.now().toString(36) + Math.random().toString(36).slice(2);

export default function JobPage() {
  const me = useStaff();
  const jobId = useParams<{ id: string }>().id;
  const [job, setJob] = useState<JobRow | null>(null);
  const [site, setSite] = useState<Site | null>(null);
  const [memoSaved, setMemoSaved] = useState<string | null>(null);
  const [checks, setChecks] = useState<CheckRow[]>([]);
  const [shots, setShots] = useState<Shot[]>([]);
  const [memo, setMemo] = useState("");
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState("");
  const [notFound, setNotFound] = useState(false);
  const memoKey = `memo:${jobId}`;

  const load = useCallback(async () => {
    const { data: j, error } = await supabase.from("v_job_board").select("*").eq("id", jobId).maybeSingle();
    if (error) { setErr(errText(error)); return; }
    if (!j) { setNotFound(true); return; }
    setJob(j as JobRow);

    const [s, jm, c, p] = await Promise.all([
      supabase.from("sites").select("address, notes").eq("id", j.site_id).maybeSingle(),
      supabase.from("jobs").select("memo").eq("id", jobId).maybeSingle(),
      supabase.from("job_checks").select("checklist_item_id, label, required, checked, sort_order")
        .eq("job_id", jobId).order("sort_order"),
      supabase.from("job_photos").select("id, phase, storage_path, created_at")
        .eq("job_id", jobId).order("created_at"),
    ]);
    setSite((s.data as Site) ?? null);
    setMemoSaved(jm.data?.memo ?? null);
    setChecks((c.data as CheckRow[]) ?? []);

    const photos = (p.data as PhotoRow[]) ?? [];
    let urls: Record<string, string> = {};
    if (photos.length) {
      const { data: signed } = await supabase.storage.from(PHOTO_BUCKET)
        .createSignedUrls(photos.map(x => x.storage_path), 3600);
      urls = Object.fromEntries((signed ?? []).map(x => [x.path ?? "", x.signedUrl ?? ""]));
    }
    setShots(photos.map(x => ({ key: x.id, id: x.id, phase: x.phase, path: x.storage_path, url: urls[x.storage_path] ?? "" })));
  }, [jobId]);

  useEffect(() => { if (me) load(); }, [me, load]);
  useEffect(() => { try { setMemo(localStorage.getItem(memoKey) ?? ""); } catch {} }, [memoKey]);
  useEffect(() => { try { localStorage.setItem(memoKey, memo); } catch {} }, [memo, memoKey]);

  if (!me) return <div className="center">불러오는 중…</div>;
  if (notFound) return <div className="center">작업을 찾을 수 없습니다. <Link href="/staff">목록으로</Link></div>;
  if (!job) return <div className="center">{err || "불러오는 중…"}</div>;

  const editable = job.status === "in_progress";
  const before = shots.filter(s => s.phase === "before" && !s.uploading).length;
  const after = shots.filter(s => s.phase === "after" && !s.uploading).length;
  const uploading = shots.some(s => s.uploading);
  const unchecked = checks.filter(c => c.required && !c.checked).length;
  const missing = [
    unchecked > 0 && `필수 체크리스트 ${unchecked}개`,
    before < job.min_before_photos && `작업 전 사진 ${job.min_before_photos - before}장 더`,
    after < job.min_after_photos && `작업 후 사진 ${job.min_after_photos - after}장 더`,
    uploading && "사진 업로드가 끝날 때까지 기다려 주세요",
  ].filter(Boolean) as string[];
  const step = job.status === "scheduled" ? 0 : job.status === "submitted" ? 4
    : unchecked > 0 ? 1 : (before < job.min_before_photos || after < job.min_after_photos) ? 2 : 3;

  async function checkIn() {
    setBusy(true); setErr("");
    const { error } = await supabase.rpc("check_in", { p_job: jobId });
    setBusy(false);
    if (error) setErr(errText(error)); else load();
  }

  async function toggle(c: CheckRow) {
    if (!editable) return;
    const next = !c.checked;
    setChecks(cs => cs.map(x => x.checklist_item_id === c.checklist_item_id ? { ...x, checked: next } : x));
    const { data, error } = await supabase.from("job_checks").update({ checked: next })
      .eq("job_id", jobId).eq("checklist_item_id", c.checklist_item_id).select("checked");
    if (error || !data?.length) {
      setChecks(cs => cs.map(x => x.checklist_item_id === c.checklist_item_id ? { ...x, checked: c.checked } : x));
      setErr(error ? errText(error) : "저장하지 못했습니다. 다시 시도해 주세요.");
    }
  }

  async function addPhotos(phase: Phase, files: FileList | null) {
    if (!files?.length) return;
    setErr("");
    for (const file of Array.from(files)) {
      const key = uid();
      const preview = URL.createObjectURL(file);
      setShots(s => [...s, { key, phase, url: preview, uploading: true }]);
      try {
        const blob = await compressImage(file);
        const path = `${jobId}/${phase}-${key}.jpg`;
        const up = await supabase.storage.from(PHOTO_BUCKET).upload(path, blob, { contentType: "image/jpeg" });
        if (up.error) throw up.error;
        const ins = await supabase.from("job_photos").insert({ job_id: jobId, phase, storage_path: path })
          .select("id").single();
        if (ins.error) { await supabase.storage.from(PHOTO_BUCKET).remove([path]); throw ins.error; }
        setShots(s => s.map(x => x.key === key ? { ...x, id: ins.data.id, path, uploading: false } : x));
      } catch (e) {
        setShots(s => s.filter(x => x.key !== key));
        URL.revokeObjectURL(preview);
        setErr("사진 업로드 실패: " + errText(e));
      }
    }
  }

  async function removePhoto(s: Shot) {
    if (!s.id || !s.path) return;
    const { error } = await supabase.from("job_photos").delete().eq("id", s.id);
    if (error) { setErr(errText(error)); return; }
    await supabase.storage.from(PHOTO_BUCKET).remove([s.path]);
    setShots(xs => xs.filter(x => x.key !== s.key));
  }

  async function submit() {
    setBusy(true); setErr("");
    const { error } = await supabase.rpc("submit_job", { p_job: jobId, p_memo: memo });
    setBusy(false);
    if (error) { setErr(errText(error)); return; }
    try { localStorage.removeItem(memoKey); } catch {}
    load();
  }

  const photoBlock = (phase: Phase, title: string, min: number, count: number) => (
    <div style={{ marginBottom: 14 }}>
      <div className="phhead">
        <b>{title}</b>
        <span className={`cnt ${count >= min ? "ok" : ""}`}>{count}/{min}장 이상</span>
      </div>
      <div className="photos">
        {shots.filter(s => s.phase === phase).map(s => (
          <div className="ph" key={s.key}>
            {s.url && <img src={s.url} alt={`${title} 사진`} />}
            {s.uploading && <div className="up">올리는 중…</div>}
            {editable && !s.uploading && (
              <button aria-label="사진 삭제" onClick={() => removePhoto(s)}>×</button>
            )}
          </div>
        ))}
        {editable && (
          <label className="addph" tabIndex={0}>
            <span>＋<br />사진 추가</span>
            <input type="file" accept="image/*" capture="environment" multiple
                   onChange={e => { addPhotos(phase, e.target.files); e.target.value = ""; }} />
          </label>
        )}
      </div>
    </div>
  );

  return (
    <main className="app">
      <div className="topbar">
        <Link href="/staff" aria-label="목록으로">‹</Link>
        <h1>{job.client_name} · {job.site_name}</h1>
        <span className={`pill ${job.status}`}>{STATUS_LABEL[job.status]}</span>
      </div>

      <section className="sec">
        <div className="steps" aria-label={`진행 단계 ${step}/4`}>
          {[1, 2, 3, 4].map(i => <span key={i} className={step >= i ? "on" : ""} />)}
        </div>

        <div className="card">
          <dl className="kv">
            <dt>예정 시간</dt><dd>{hm(job.scheduled_start)} ~ {hm(job.scheduled_end)}</dd>
            <dt>작업</dt><dd>{job.service_type}</dd>
            {site?.address && <><dt>주소</dt><dd>{site.address}</dd></>}
            {site?.notes && <><dt>현장 안내</dt><dd>{site.notes}</dd></>}
            <dt>도착 체크인</dt>
            <dd>{job.checked_in_at ? `${hm(job.checked_in_at)}${job.late_minutes ? ` (${job.late_minutes}분 늦음)` : ""}` : "-"}</dd>
            {job.submitted_at && <><dt>보고 전송</dt><dd>{hm(job.submitted_at)}</dd></>}
          </dl>
        </div>

        {err && <div className="err" role="alert">{err}</div>}

        {job.status !== "scheduled" && (
          <>
            <h2>체크리스트 {checks.filter(c => c.checked).length}/{checks.length}</h2>
            {checks.map(c => (
              <button key={c.checklist_item_id} className={`check ${c.checked ? "on" : ""}`}
                      onClick={() => toggle(c)} disabled={!editable} aria-pressed={c.checked}>
                <span className="box">{c.checked ? "✓" : ""}</span>
                <span>{c.label} {!c.required && <small>(선택)</small>}</span>
              </button>
            ))}

            <h2>사진</h2>
            <div className="card">
              {photoBlock("before", "작업 전", job.min_before_photos, before)}
              {photoBlock("after", "작업 후", job.min_after_photos, after)}
            </div>

            <h2>특이사항</h2>
            {editable ? (
              <textarea value={memo} onChange={e => setMemo(e.target.value)}
                        placeholder="파손, 요청사항, 다음 방문 시 확인할 것 (없으면 비워 두세요)" />
            ) : (
              <div className="card">{memoSaved || <span className="muted">없음</span>}</div>
            )}
          </>
        )}

        {job.status === "submitted" && (
          <div className="notice blue" style={{ marginTop: 12 }}>
            보고가 전송되어 고객사 보고서에 게시되었습니다. 수정이 필요하면 본사에 요청하세요.
          </div>
        )}
      </section>

      <div className="dock"><div>
        {job.status === "scheduled" && (
          <button className="btn" onClick={checkIn} disabled={busy}>
            {busy ? "기록 중…" : "도착 체크인"}
          </button>
        )}
        {editable && (
          <>
            {missing.length > 0 && <ul className="missing">{missing.map(m => <li key={m}>{m}</li>)}</ul>}
            <button className="btn" onClick={submit} disabled={busy || missing.length > 0}>
              {busy ? "전송 중…" : "작업 완료 보고 전송"}
            </button>
          </>
        )}
        {job.status === "submitted" && <Link className="btn ghost" href="/staff">오늘 일정으로</Link>}
      </div></div>
    </main>
  );
}
