-- 이안클린 운영시스템: 업무 함수
-- 직원은 jobs 표를 직접 수정할 수 없고, 아래 함수(RPC)로만 체크인·보고 전송을 한다.
-- 그래서 체크인·전송 시각은 휴대폰 시계가 아니라 서버 시각(now())으로만 기록된다.

-- ───────────── 권한 판별 보조 함수 ─────────────
-- security definer: RLS 정책 안에서 다른 표를 조회할 때 정책끼리 서로 참조하며 무한 반복되는 것을 막는다.
create or replace function app_role() returns user_role
language sql stable security definer set search_path = public as $$
  select role from profiles where id = auth.uid() and active
$$;

create or replace function app_client_id() returns uuid
language sql stable security definer set search_path = public as $$
  select client_id from profiles where id = auth.uid() and active and role = 'client'
$$;

create or replace function is_admin() returns boolean
language sql stable security definer set search_path = public as $$
  select coalesce(app_role() = 'admin', false)
$$;

create or replace function setting_int(p_key text) returns integer
language sql stable security definer set search_path = public as $$
  select (value #>> '{}')::integer from settings where key = p_key
$$;

create or replace function setting_bool(p_key text) returns boolean
language sql stable security definer set search_path = public as $$
  select (value #>> '{}')::boolean from settings where key = p_key
$$;

-- 직원이 배정받은(배정된 적 있는) 현장
create or replace function staff_site_ids() returns setof uuid
language sql stable security definer set search_path = public as $$
  select site_id from jobs      where staff_id = auth.uid()
  union
  select site_id from schedules where staff_id = auth.uid() and active
$$;

-- 작업 열람 가능 여부. 고객은 보고 전송(submitted)된 작업의 세부 내용만 본다.
create or replace function can_read_job_detail(p_job uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select case app_role()
    when 'admin'  then true
    when 'staff'  then exists (select 1 from jobs where id = p_job and staff_id = auth.uid())
    when 'client' then exists (select 1 from jobs j join sites s on s.id = j.site_id
                               where j.id = p_job and j.status = 'submitted'
                                 and s.client_id = app_client_id())
    else false end
$$;

-- 작업 입력 가능 여부: 담당 직원 본인 + 진행 중 상태일 때만
create or replace function can_edit_job(p_job uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from jobs
                 where id = p_job and staff_id = auth.uid() and status = 'in_progress')
$$;

-- 문자열 → uuid 안전 변환 (Storage 경로 검사용). 형식이 틀리면 null.
create or replace function try_uuid(p text) returns uuid
language plpgsql immutable as $$
begin
  return p::uuid;
exception when others then
  return null;
end $$;

-- ───────────── 작업 생성 ─────────────
-- 작업에 체크리스트 항목을 복사한다 (서비스 종류 공통 항목 + 현장 전용 항목)
create or replace function fill_job_checks(p_job uuid) returns void
language sql security definer set search_path = public as $$
  insert into job_checks (job_id, checklist_item_id, label, required, sort_order)
  select j.id, ci.id, ci.label, ci.required,
         ci.sort_order + case when ci.site_id is not null then 1000 else 0 end
  from jobs j
  join sites s on s.id = j.site_id
  join checklist_items ci
    on ci.active and (ci.service_type_id = s.service_type_id or ci.site_id = s.id)
  where j.id = p_job
  on conflict do nothing
$$;

-- 정기 일정으로 해당 날짜의 작업을 만든다. 여러 번 실행해도 중복 생성되지 않는다.
create or replace function generate_jobs(p_date date default (now() at time zone 'Asia/Seoul')::date)
returns integer
language plpgsql security definer set search_path = public as $$
declare
  v_count integer := 0;
  v_job   uuid;
begin
  if auth.uid() is not null and not is_admin() then
    raise exception '권한 없음' using errcode = '42501';
  end if;

  for v_job in
    insert into jobs (site_id, schedule_id, staff_id, work_date, scheduled_start, scheduled_end)
    select sc.site_id, sc.id, sc.staff_id, p_date,
           (p_date + sc.start_time) at time zone 'Asia/Seoul',
           (p_date + sc.end_time)   at time zone 'Asia/Seoul'
    from schedules sc
    join sites s on s.id = sc.site_id and s.active
    where sc.active
      and extract(dow from p_date)::smallint = any (sc.weekdays)
      and sc.effective_from <= p_date
      and (sc.effective_to is null or sc.effective_to >= p_date)
    on conflict (schedule_id, work_date) do nothing
    returning id
  loop
    perform fill_job_checks(v_job);
    v_count := v_count + 1;
  end loop;
  return v_count;
end $$;

-- ───────────── 직원: 체크인 ─────────────
create or replace function check_in(p_job uuid) returns jobs
language plpgsql security definer set search_path = public as $$
declare
  j      jobs;
  v_late integer;
begin
  select * into j from jobs where id = p_job for update;
  if not found or j.staff_id is distinct from auth.uid() then
    raise exception '본인에게 배정된 작업이 아닙니다' using errcode = '42501';
  end if;
  if j.status <> 'scheduled' then
    raise exception '이미 체크인했거나 종료된 작업입니다 (상태: %)', j.status;
  end if;

  v_late := greatest(0, floor(extract(epoch from now() - j.scheduled_start) / 60))::integer;

  update jobs set status = 'in_progress', checked_in_at = now(), late_minutes = v_late
  where id = p_job returning * into j;

  perform fill_job_checks(p_job);  -- 작업 생성 뒤 추가된 항목 반영

  if v_late >= setting_int('late_warning_min') then
    insert into issues (kind, severity, job_id, detail)
    values ('late_checkin',
            case when v_late >= setting_int('no_checkin_critical_min') then 'critical' else 'warning' end::judgement,
            p_job, v_late || '분 늦은 체크인')
    on conflict do nothing;
  end if;
  return j;
end $$;

-- ───────────── 직원: 보고 전송 ─────────────
create or replace function submit_job(p_job uuid, p_memo text default null) returns jobs
language plpgsql security definer set search_path = public as $$
declare
  j          jobs;
  st         service_types;
  c          clients;
  s          sites;
  v_unchecked integer;
  v_before    integer;
  v_after     integer;
  v_problems  text[] := '{}';
  v_judge     judgement := 'ok';
begin
  select * into j from jobs where id = p_job for update;
  if not found or j.staff_id is distinct from auth.uid() then
    raise exception '본인에게 배정된 작업이 아닙니다' using errcode = '42501';
  end if;
  if j.status <> 'in_progress' then
    raise exception '진행 중인 작업만 보고할 수 있습니다 (상태: %)', j.status;
  end if;

  select * into s  from sites s0 where s0.id = j.site_id;
  select * into st from service_types where id = s.service_type_id;
  select * into c  from clients where id = s.client_id;

  select count(*) filter (where required and not checked) into v_unchecked
    from job_checks where job_id = p_job;
  select count(*) filter (where phase = 'before'),
         count(*) filter (where phase = 'after')
    into v_before, v_after
    from job_photos where job_id = p_job;

  if v_unchecked > 0 then
    v_problems := v_problems || format('필수 체크리스트 %s개 미완료', v_unchecked);
  end if;
  if v_before < st.min_before_photos or v_after < st.min_after_photos then
    v_problems := v_problems || format('사진 부족 (작업 전 %s/%s, 작업 후 %s/%s)',
                                       v_before, st.min_before_photos, v_after, st.min_after_photos);
  end if;

  if array_length(v_problems, 1) > 0 and setting_bool('enforce_on_submit') then
    raise exception '보고 기준 미달: %', array_to_string(v_problems, ', ')
      using errcode = 'P0001';
  end if;

  -- 판정: 늦은 체크인·기준 미달 = 주의, 이상 기준 이상 지각 = 이상
  if coalesce(j.late_minutes, 0) >= setting_int('no_checkin_critical_min') then
    v_judge := 'critical';
  elsif coalesce(j.late_minutes, 0) >= setting_int('late_warning_min')
        or array_length(v_problems, 1) > 0 then
    v_judge := 'warning';
  end if;

  if v_unchecked > 0 then
    insert into issues (kind, severity, job_id, detail)
    values ('checklist_incomplete', 'warning', p_job, v_unchecked || '개 미완료 상태로 보고')
    on conflict do nothing;
  end if;
  if v_before < st.min_before_photos or v_after < st.min_after_photos then
    insert into issues (kind, severity, job_id, detail)
    values ('photo_short', 'warning', p_job,
            format('작업 전 %s/%s, 작업 후 %s/%s', v_before, st.min_before_photos, v_after, st.min_after_photos))
    on conflict do nothing;
  end if;

  update jobs
     set status = 'submitted', submitted_at = now(),
         memo = nullif(trim(p_memo), ''), judgement = v_judge
   where id = p_job
  returning * into j;

  -- 고객사가 알림톡 수신을 켜 둔 경우 발송 대기열에 넣는다
  if c.notify_alimtalk and c.contact_phone is not null then
    insert into notification_outbox (client_id, template_code, to_phone, payload)
    values (c.id, 'REPORT_PUBLISHED', c.contact_phone,
            jsonb_build_object('client', c.name, 'site', s.name,
                               'date', to_char(j.work_date, 'YYYY-MM-DD'), 'job_id', j.id));
  end if;
  return j;
end $$;

-- ───────────── 본사: 고객 요청 답변·직원 전달 ─────────────
create or replace function answer_request(
  p_request      uuid,
  p_reply        text,                  -- 고객에게 보이는 답변 (null 이면 답변 없이 전달만)
  p_forward_to   uuid default null,     -- 전달받을 직원
  p_staff_note   text default null      -- 직원에게만 보이는 전달 내용
) returns requests
language plpgsql security definer set search_path = public as $$
declare
  r requests;
begin
  if not is_admin() then
    raise exception '권한 없음' using errcode = '42501';
  end if;
  select * into r from requests where id = p_request for update;
  if not found then raise exception '요청이 없습니다'; end if;

  if p_forward_to is not null then
    if not exists (select 1 from profiles where id = p_forward_to and role = 'staff' and active) then
      raise exception '전달 대상이 직원이 아닙니다';
    end if;
    insert into request_messages (request_id, body, internal, to_staff)
    values (p_request, coalesce(nullif(trim(p_staff_note), ''), r.body), true, p_forward_to);
  end if;

  if nullif(trim(p_reply), '') is not null then
    insert into request_messages (request_id, body, internal) values (p_request, p_reply, false);
    update requests set status = 'answered', answered_at = now() where id = p_request returning * into r;
    update issues set resolved_at = now(), resolved_by = auth.uid()
     where request_id = p_request and kind = 'request_unanswered' and resolved_at is null;
  elsif p_forward_to is not null and r.status = 'open' then
    update requests set status = 'forwarded' where id = p_request returning * into r;
  end if;
  return r;
end $$;

-- ───────────── 자동 판정 (5분마다 실행) ─────────────
create or replace function evaluate_operations() returns integer
language plpgsql security definer set search_path = public as $$
declare
  v_new integer := 0;
  v_n   integer;
begin
  -- 예정 시작 + 기준 시간이 지났는데 체크인이 없는 작업
  insert into issues (kind, severity, job_id, detail)
  select 'no_checkin', 'critical', j.id,
         '예정 ' || to_char(j.scheduled_start at time zone 'Asia/Seoul', 'HH24:MI') || ' 이후 체크인 없음'
  from jobs j
  where j.status = 'scheduled'
    and now() > j.scheduled_start + make_interval(mins => setting_int('no_checkin_critical_min'))
  on conflict do nothing;
  get diagnostics v_n = row_count; v_new := v_new + v_n;

  -- 기준 시간 동안 답변 없는 고객 요청
  insert into issues (kind, severity, request_id, detail)
  select 'request_unanswered', 'critical', r.id, '접수 후 ' || setting_int('request_sla_hours') || '시간 경과'
  from requests r
  where r.status in ('open', 'forwarded')
    and now() > r.created_at + make_interval(hours => setting_int('request_sla_hours'))
  on conflict do nothing;
  get diagnostics v_n = row_count; v_new := v_new + v_n;

  return v_new;
end $$;

-- ───────────── 트리거 ─────────────
-- 체크 시각은 서버가 기록
create or replace function trg_job_checks_time() returns trigger
language plpgsql as $$
begin
  new.checked_at := case when new.checked then now() else null end;
  return new;
end $$;
create trigger job_checks_time before update of checked on job_checks
  for each row when (old.checked is distinct from new.checked)
  execute function trg_job_checks_time();

-- 고객이 요청을 남기면 소속 고객사·작성자를 서버가 채운다 (다른 고객사 명의 작성 방지)
create or replace function trg_requests_owner() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if app_role() = 'client' then
    new.client_id  := app_client_id();
    new.created_by := auth.uid();
    new.status     := 'open';
  end if;
  return new;
end $$;
create trigger requests_owner before insert on requests
  for each row execute function trg_requests_owner();

-- 고객의 새 글이 달리면 답변 완료 요청을 다시 열린 상태로
create or replace function trg_request_reopen() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if not new.internal and app_role() = 'client' then
    update requests set status = 'open'
     where id = new.request_id and status = 'answered';
  end if;
  return new;
end $$;
create trigger request_reopen after insert on request_messages
  for each row execute function trg_request_reopen();

-- ───────────── 대시보드용 뷰 ─────────────
-- 고객·직원 화면에 이름만 보여주기 위한 최소 정보 (전화번호 등은 제외)
create view staff_directory as
select id, name from profiles where role in ('admin', 'staff') and active;

-- security_invoker: 조회하는 사람의 RLS 권한이 그대로 적용된다.
create view v_job_board with (security_invoker = true) as
select j.id, j.work_date, j.status, j.judgement,
       j.scheduled_start, j.scheduled_end, j.checked_in_at, j.submitted_at, j.late_minutes,
       s.id as site_id, s.name as site_name, c.id as client_id, c.name as client_name,
       st.name as service_type, j.staff_id, p.name as staff_name,
       (select count(*) from job_checks k where k.job_id = j.id and k.checked)  as checks_done,
       (select count(*) from job_checks k where k.job_id = j.id)                 as checks_total,
       (select count(*) from job_photos f where f.job_id = j.id and f.phase = 'before') as photos_before,
       (select count(*) from job_photos f where f.job_id = j.id and f.phase = 'after')  as photos_after,
       st.min_before_photos, st.min_after_photos,
       (select count(*) from issues i where i.job_id = j.id and i.resolved_at is null) as open_issues
from jobs j
join sites s          on s.id = j.site_id
join clients c        on c.id = s.client_id
join service_types st on st.id = s.service_type_id
left join staff_directory p on p.id = j.staff_id;

