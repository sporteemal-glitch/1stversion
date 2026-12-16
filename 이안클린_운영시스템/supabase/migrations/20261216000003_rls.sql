-- 이안클린 운영시스템: 접근 권한 (Row Level Security)
-- 원칙
--   본사(admin) : 전부 조회·수정
--   직원(staff) : 본인에게 배정된 작업과 그 현장만. 작업 상태·시각은 함수로만 변경
--   고객(client): 자기 고객사의 현장·작업만. 사진·체크리스트·메모는 보고 전송된 작업만
--   비로그인(anon): 아무것도 볼 수 없음

-- ───────────── 기본 권한 ─────────────
revoke all on all tables    in schema public from anon;
revoke all on all functions in schema public from anon, public;
revoke all on all tables    in schema public from authenticated;

grant select, insert, update, delete on all tables in schema public to authenticated;
-- 직원은 체크리스트의 '체크 여부'만 바꿀 수 있다 (문구·필수 여부 변경 불가)
revoke update on job_checks from authenticated;
grant  update (checked) on job_checks to authenticated;
-- 직원·고객이 직접 실행할 수 있는 함수
grant execute on function check_in(uuid), submit_job(uuid, text),
                          answer_request(uuid, text, uuid, text),
                          generate_jobs(date) to authenticated;
-- RLS 정책 안에서 쓰는 보조 함수
grant execute on function app_role(), app_client_id(), is_admin(), staff_site_ids(),
                          can_read_job_detail(uuid), can_edit_job(uuid), try_uuid(text),
                          setting_int(text), setting_bool(text) to authenticated;
-- evaluate_operations, fill_job_checks 는 스케줄러(서버)만 실행

-- requests ↔ request_messages 정책이 서로를 조회하면 무한 반복이 되므로 보조 함수로 끊는다
create or replace function client_request_ids() returns setof uuid
language sql stable security definer set search_path = public as $$
  select id from requests where client_id = app_client_id()
$$;
create or replace function forwarded_request_ids() returns setof uuid
language sql stable security definer set search_path = public as $$
  select request_id from request_messages where to_staff = auth.uid()
$$;
grant execute on function client_request_ids(), forwarded_request_ids() to authenticated;

-- ───────────── RLS 활성화 ─────────────
alter table settings            enable row level security;
alter table clients             enable row level security;
alter table service_types       enable row level security;
alter table sites               enable row level security;
alter table profiles            enable row level security;
alter table checklist_items     enable row level security;
alter table schedules           enable row level security;
alter table jobs                enable row level security;
alter table job_checks          enable row level security;
alter table job_photos          enable row level security;
alter table notices             enable row level security;
alter table requests            enable row level security;
alter table request_messages    enable row level security;
alter table issues              enable row level security;
alter table notification_outbox enable row level security;

-- 본사: 모든 표 전체 권한
do $$
declare t text;
begin
  foreach t in array array['settings','clients','service_types','sites','profiles','checklist_items',
                           'schedules','jobs','job_checks','job_photos','notices','requests',
                           'request_messages','issues','notification_outbox']
  loop
    execute format('create policy admin_all on %I for all to authenticated using (is_admin()) with check (is_admin())', t);
  end loop;
end $$;

-- ───────────── 기준 정보 ─────────────
create policy read_settings on settings for select to authenticated using (true);
create policy read_service_types on service_types for select to authenticated using (true);

create policy client_own on clients for select to authenticated
  using (id = app_client_id());
create policy staff_assigned on clients for select to authenticated
  using (app_role() = 'staff' and id in (select client_id from sites where id in (select staff_site_ids())));

create policy client_own on sites for select to authenticated
  using (client_id = app_client_id());
create policy staff_assigned on sites for select to authenticated
  using (app_role() = 'staff' and id in (select staff_site_ids()));

-- 프로필: 본인 것만 (다른 사람 이름은 staff_directory 뷰로)
create policy self on profiles for select to authenticated using (id = auth.uid());

create policy staff_read on checklist_items for select to authenticated
  using (app_role() = 'staff');
create policy client_own on checklist_items for select to authenticated
  using (site_id in (select id from sites where client_id = app_client_id())
         or service_type_id in (select service_type_id from sites where client_id = app_client_id()));

create policy staff_own on schedules for select to authenticated
  using (staff_id = auth.uid());

-- ───────────── 작업 ─────────────
-- 직원·고객은 jobs 를 조회만 한다. 변경은 check_in / submit_job 함수로.
create policy staff_own on jobs for select to authenticated
  using (staff_id = auth.uid());
create policy client_own on jobs for select to authenticated
  using (site_id in (select id from sites where client_id = app_client_id()));

create policy read_detail on job_checks for select to authenticated
  using (can_read_job_detail(job_id));
create policy staff_check on job_checks for update to authenticated
  using (can_edit_job(job_id)) with check (can_edit_job(job_id));

create policy read_detail on job_photos for select to authenticated
  using (can_read_job_detail(job_id));
create policy staff_upload on job_photos for insert to authenticated
  with check (can_edit_job(job_id) and uploaded_by = auth.uid()
              and storage_path like job_id::text || '/%');
create policy staff_remove on job_photos for delete to authenticated
  using (can_edit_job(job_id) and uploaded_by = auth.uid());

-- ───────────── 소통 ─────────────
create policy staff_read on notices for select to authenticated
  using (app_role() = 'staff' and (staff_id is null or staff_id = auth.uid()));

create policy client_own on requests for select to authenticated
  using (client_id = app_client_id());
create policy client_create on requests for insert to authenticated
  with check (client_id = app_client_id()
              and (site_id is null or site_id in (select id from sites where client_id = app_client_id()))
              and (job_id  is null or job_id  in (select id from jobs  where site_id in
                                                  (select id from sites where client_id = app_client_id()))));
create policy staff_forwarded on requests for select to authenticated
  using (app_role() = 'staff' and id in (select forwarded_request_ids()));

create policy client_public on request_messages for select to authenticated
  using (not internal and request_id in (select client_request_ids()));
create policy client_write on request_messages for insert to authenticated
  with check (not internal and to_staff is null and author_id = auth.uid()
              and request_id in (select client_request_ids()));
create policy staff_forwarded on request_messages for select to authenticated
  using (to_staff = auth.uid());

-- issues, notification_outbox: 본사만 (위의 admin_all). 서버 함수는 RLS를 우회한다.

-- 뷰 권한
revoke all on v_job_board, staff_directory from anon;
grant select on v_job_board, staff_directory to authenticated;
