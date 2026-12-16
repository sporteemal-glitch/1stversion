-- 이안클린 운영시스템: 사진 저장소 권한 + 자동 실행 일정
-- 사진 경로 규칙: job-photos 버킷 / {job_id}/{파일명}.jpg

-- ───────────── 사진 버킷 (비공개) ─────────────
insert into storage.buckets (id, name, public)
values ('job-photos', 'job-photos', false)
on conflict (id) do nothing;

-- 업로드: 담당 직원 + 진행 중 작업의 폴더에만
create policy job_photos_upload on storage.objects for insert to authenticated
  with check (bucket_id = 'job-photos'
              and can_edit_job(try_uuid((storage.foldername(name))[1])));

-- 조회: 작업 열람 권한과 동일 (고객은 보고 전송된 작업만)
create policy job_photos_read on storage.objects for select to authenticated
  using (bucket_id = 'job-photos'
         and can_read_job_detail(try_uuid((storage.foldername(name))[1])));

-- 삭제: 보고 전송 전, 본인이 올린 사진만 / 본사는 전부
create policy job_photos_delete on storage.objects for delete to authenticated
  using (bucket_id = 'job-photos'
         and (is_admin()
              or (owner_id = auth.uid()::text
                  and can_edit_job(try_uuid((storage.foldername(name))[1])))));

-- ───────────── 자동 실행 (pg_cron) ─────────────
-- Supabase 대시보드 Database > Extensions 에서 pg_cron 을 켜면 적용된다.
-- pg_cron 이 없는 환경(로컬 시험 등)에서는 건너뛴다.
do $$
begin
  if exists (select 1 from pg_available_extensions where name = 'pg_cron') then
    create extension if not exists pg_cron;
    -- 매일 05:00 KST (= 20:00 UTC 전날) 그날 작업 생성
    perform cron.schedule('generate-jobs', '0 20 * * *',
      $job$ select public.generate_jobs((now() at time zone 'Asia/Seoul')::date) $job$);
    -- 5분마다 미체크인·미답변 판정
    perform cron.schedule('evaluate-operations', '*/5 * * * *',
      $job$ select public.evaluate_operations() $job$);
  else
    raise notice 'pg_cron 없음: 자동 실행 일정은 등록하지 않음';
  end if;
end $$;
