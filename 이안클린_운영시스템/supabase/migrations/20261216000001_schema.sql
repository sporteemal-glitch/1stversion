-- 이안클린 운영시스템: 테이블 구조
-- 대상: Supabase (PostgreSQL 15+). auth.users 는 Supabase Auth 가 관리한다.
-- 시간대: 모든 시각은 timestamptz 로 저장하고, 날짜·요일 계산은 Asia/Seoul 기준으로 한다.

create extension if not exists pgcrypto;

-- ───────────── 열거형 ─────────────
create type user_role      as enum ('admin', 'staff', 'client');
create type job_status     as enum ('scheduled', 'in_progress', 'submitted', 'cancelled');
create type judgement      as enum ('ok', 'warning', 'critical');
create type photo_phase    as enum ('before', 'after');
create type issue_kind     as enum ('no_checkin', 'late_checkin', 'photo_short',
                                    'checklist_incomplete', 'request_unanswered');
create type request_status as enum ('open', 'forwarded', 'answered', 'closed');
create type outbox_status  as enum ('pending', 'sent', 'failed', 'skipped');

-- ───────────── 설정값 (판정 기준 등) ─────────────
-- 미팅 후 기준이 바뀌어도 코드 수정 없이 값만 바꾸도록 분리한다.
create table settings (
  key         text primary key,
  value       jsonb not null,
  description text,
  updated_at  timestamptz not null default now()
);

insert into settings (key, value, description) values
  ('late_warning_min',        '15',   '예정 시작 후 이 시간(분) 이상 늦은 체크인 = 주의'),
  ('no_checkin_critical_min', '30',   '예정 시작 후 이 시간(분)까지 체크인 없음 = 이상'),
  ('request_sla_hours',       '24',   '고객 요청이 이 시간 동안 미답변 = 이상'),
  ('enforce_on_submit',       'true', 'true: 체크리스트·사진 기준 미달이면 보고 전송 불가 / false: 전송은 되고 주의로 판정');

-- ───────────── 기준 정보 ─────────────
-- 고객사
create table clients (
  id              uuid primary key default gen_random_uuid(),
  name            text not null,
  contact_name    text,
  contact_phone   text,             -- 알림톡 수신 번호
  notify_alimtalk boolean not null default false,  -- 보고서 게시 시 알림톡 발송 여부
  active          boolean not null default true,
  created_at      timestamptz not null default now()
);

-- 서비스 종류 (예: 사무실 정기 청소, 계단 청소). 종류별로 사진 기준이 다르다.
create table service_types (
  id                uuid primary key default gen_random_uuid(),
  name              text not null unique,
  min_before_photos smallint not null default 1 check (min_before_photos >= 0),
  min_after_photos  smallint not null default 2 check (min_after_photos >= 0),
  active            boolean not null default true
);

-- 현장 (고객사 1곳에 여러 현장 가능)
create table sites (
  id              uuid primary key default gen_random_uuid(),
  client_id       uuid not null references clients(id) on delete restrict,
  service_type_id uuid not null references service_types(id),
  name            text not null,
  address         text,
  notes           text,             -- 출입 방법 등 직원 안내
  active          boolean not null default true,
  created_at      timestamptz not null default now()
);
create index on sites (client_id);

-- 사용자 프로필 (auth.users 1:1). 역할과 소속 고객사를 가진다.
create table profiles (
  id         uuid primary key references auth.users(id) on delete cascade,
  role       user_role not null,
  name       text not null,
  phone      text,
  client_id  uuid references clients(id),   -- role = client 일 때만
  active     boolean not null default true,
  created_at timestamptz not null default now(),
  constraint client_role_has_client check ((role = 'client') = (client_id is not null))
);

-- 체크리스트 항목: 서비스 종류 공통 항목 또는 특정 현장 전용 항목
create table checklist_items (
  id              uuid primary key default gen_random_uuid(),
  service_type_id uuid references service_types(id) on delete cascade,
  site_id         uuid references sites(id) on delete cascade,
  label           text not null,
  required        boolean not null default true,
  sort_order      smallint not null default 0,
  active          boolean not null default true,
  constraint one_scope check (num_nonnulls(service_type_id, site_id) = 1)
);

-- 정기 일정: 현장·요일·시간·담당 직원. 매일 이 표에서 그날의 작업(jobs)을 만든다.
create table schedules (
  id             uuid primary key default gen_random_uuid(),
  site_id        uuid not null references sites(id) on delete cascade,
  staff_id       uuid not null references profiles(id),
  weekdays       smallint[] not null check (weekdays <@ array[0,1,2,3,4,5,6]::smallint[]), -- 0=일 … 6=토
  start_time     time not null,
  end_time       time not null check (end_time > start_time),
  effective_from date not null default current_date,
  effective_to   date,
  active         boolean not null default true
);
create index on schedules (site_id);

-- ───────────── 작업 ─────────────
-- 특정 날짜의 작업 1건. 직원 보고의 단위이자 고객 보고서의 단위.
create table jobs (
  id              uuid primary key default gen_random_uuid(),
  site_id         uuid not null references sites(id),
  schedule_id     uuid references schedules(id) on delete set null,
  staff_id        uuid not null references profiles(id),   -- 대타 시 본사가 변경
  work_date       date not null,
  scheduled_start timestamptz not null,
  scheduled_end   timestamptz not null,
  status          job_status not null default 'scheduled',
  checked_in_at   timestamptz,       -- 서버 시각으로만 기록 (위치 정보 없음)
  submitted_at    timestamptz,
  memo            text,              -- 특이사항. 보고 전송 시 확정
  judgement       judgement,         -- 보고 전송 시 계산
  late_minutes    integer,
  created_at      timestamptz not null default now(),
  unique (schedule_id, work_date)
);
create index on jobs (work_date);
create index on jobs (staff_id, work_date);
create index on jobs (site_id, work_date);

-- 작업별 체크리스트 결과. 항목 문구를 복사해 두어 나중에 항목이 바뀌어도 과거 보고서가 유지된다.
create table job_checks (
  job_id            uuid not null references jobs(id) on delete cascade,
  checklist_item_id uuid not null references checklist_items(id),
  label             text not null,
  required          boolean not null,
  sort_order        smallint not null default 0,
  checked           boolean not null default false,
  checked_at        timestamptz,
  primary key (job_id, checklist_item_id)
);

-- 작업 사진. 파일은 Storage 버킷 job-photos 의 '{job_id}/{파일명}' 경로에 저장한다.
create table job_photos (
  id           uuid primary key default gen_random_uuid(),
  job_id       uuid not null references jobs(id) on delete cascade,
  phase        photo_phase not null,
  storage_path text not null unique,
  uploaded_by  uuid not null references profiles(id) default auth.uid(),
  created_at   timestamptz not null default now()
);
create index on job_photos (job_id);

-- ───────────── 소통 ─────────────
-- 본사 공지 (전체 또는 특정 직원·현장 대상)
create table notices (
  id          uuid primary key default gen_random_uuid(),
  body        text not null,
  staff_id    uuid references profiles(id),  -- null = 전 직원
  site_id     uuid references sites(id),
  visible_on  date not null default current_date,
  created_by  uuid references profiles(id) default auth.uid(),
  created_at  timestamptz not null default now()
);

-- 고객 요청·문의
create table requests (
  id          uuid primary key default gen_random_uuid(),
  client_id   uuid not null references clients(id),
  site_id     uuid references sites(id),
  job_id      uuid references jobs(id),
  body        text not null,
  status      request_status not null default 'open',
  created_by  uuid not null references profiles(id) default auth.uid(),
  created_at  timestamptz not null default now(),
  answered_at timestamptz
);
create index on requests (client_id, created_at desc);

-- 요청에 달리는 글. internal = true 는 본사→직원 전달용이며 고객에게 보이지 않는다.
create table request_messages (
  id         uuid primary key default gen_random_uuid(),
  request_id uuid not null references requests(id) on delete cascade,
  author_id  uuid not null references profiles(id) default auth.uid(),
  body       text not null,
  internal   boolean not null default false,
  to_staff   uuid references profiles(id),   -- internal 일 때 전달받는 직원
  created_at timestamptz not null default now()
);
create index on request_messages (request_id);

-- ───────────── 모니터링 ─────────────
-- 확인 필요 항목 (대시보드). 자동 판정이 만들고, 본사가 확인 처리한다.
create table issues (
  id          uuid primary key default gen_random_uuid(),
  kind        issue_kind not null,
  severity    judgement not null check (severity <> 'ok'),
  job_id      uuid references jobs(id) on delete cascade,
  request_id  uuid references requests(id) on delete cascade,
  detail      text,
  detected_at timestamptz not null default now(),
  resolved_at timestamptz,
  resolved_by uuid references profiles(id),
  constraint one_target check (num_nonnulls(job_id, request_id) = 1)
);
-- 같은 대상에 같은 종류의 이슈는 하나만 (판정 작업을 반복 실행해도 중복 생성되지 않음)
create unique index issues_job_kind     on issues (job_id, kind)     where job_id is not null;
create unique index issues_request_kind on issues (request_id, kind) where request_id is not null;
create index on issues (resolved_at) where resolved_at is null;

-- 알림톡 발송 대기열. DB는 쌓기만 하고, 실제 발송은 서버 함수(Edge Function)가 처리한다.
create table notification_outbox (
  id            uuid primary key default gen_random_uuid(),
  client_id     uuid not null references clients(id),
  template_code text not null,           -- 카카오 심사를 통과한 템플릿 코드
  to_phone      text not null,
  payload       jsonb not null,          -- 템플릿 변수
  status        outbox_status not null default 'pending',
  attempts      smallint not null default 0,
  last_error    text,
  created_at    timestamptz not null default now(),
  sent_at       timestamptz
);
create index on notification_outbox (status) where status = 'pending';
