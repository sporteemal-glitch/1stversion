-- 이안클린 운영시스템: 업무 흐름 + 접근 권한 시험
-- 실행: tests/run_local.sh  (빈 PostgreSQL 에 스텁 → 마이그레이션 → seed → 이 파일 순서로 적용)
-- 실패하면 ASSERT 오류로 즉시 중단된다.
\set ON_ERROR_STOP on
\set QUIET on

-- ───────── 준비: 사용자·일정 (관리자 권한으로) ─────────
insert into auth.users (id) values
  ('a0000000-0000-0000-0000-000000000001'), ('a0000000-0000-0000-0000-000000000002'),
  ('a0000000-0000-0000-0000-000000000003'), ('a0000000-0000-0000-0000-000000000004'),
  ('a0000000-0000-0000-0000-000000000005');
insert into profiles (id, role, name, client_id) values
  ('a0000000-0000-0000-0000-000000000001', 'admin',  '본사 관리자', null),
  ('a0000000-0000-0000-0000-000000000002', 'staff',  '직원1',       null),
  ('a0000000-0000-0000-0000-000000000003', 'staff',  '직원2',       null),
  ('a0000000-0000-0000-0000-000000000004', 'client', '고객A 담당',  '20000000-0000-0000-0000-00000000000a'),
  ('a0000000-0000-0000-0000-000000000005', 'client', '고객B 담당',  '20000000-0000-0000-0000-00000000000b');
insert into schedules (site_id, staff_id, weekdays, start_time, end_time, effective_from) values
  ('30000000-0000-0000-0000-00000000000a', 'a0000000-0000-0000-0000-000000000002', '{0,1,2,3,4,5,6}', '08:50', '10:00', '2026-01-01'),
  ('30000000-0000-0000-0000-00000000000b', 'a0000000-0000-0000-0000-000000000002', '{0,1,2,3,4,5,6}', '10:30', '11:30', '2026-01-01'),
  ('30000000-0000-0000-0000-00000000000c', 'a0000000-0000-0000-0000-000000000003', '{0,1,2,3,4,5,6}', '09:00', '10:00', '2026-01-01');

-- 1. 작업 생성: 3건, 재실행해도 0건
do $$ begin
  assert generate_jobs(current_date) = 3, '작업 3건 생성';
  assert generate_jobs(current_date) = 0, '재실행 시 중복 생성 없음';
  assert (select count(*) from job_checks) = 5 + 4 + 3, '체크리스트 복사 (A: 공통4+전용1, B: 4, C: 3)';
end $$;

-- 시험용으로 예정 시각을 현재 기준으로 맞춘다: A 20분 전, B 10분 후, C 40분 전
update jobs set scheduled_start = now() - interval '20 min' where site_id = '30000000-0000-0000-0000-00000000000a';
update jobs set scheduled_start = now() + interval '10 min' where site_id = '30000000-0000-0000-0000-00000000000b';
update jobs set scheduled_start = now() - interval '40 min' where site_id = '30000000-0000-0000-0000-00000000000c';

create temp table ids as
select (select id from jobs where site_id = '30000000-0000-0000-0000-00000000000a') as job_a,
       (select id from jobs where site_id = '30000000-0000-0000-0000-00000000000b') as job_b,
       (select id from jobs where site_id = '30000000-0000-0000-0000-00000000000c') as job_c;
grant select on ids to authenticated, anon;

-- ───────── 직원1 ─────────
set role authenticated;
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000002';

do $$
declare n int;
begin
  assert (select count(*) from jobs) = 2, '직원1은 본인 작업 2건만 보임';
  assert (select count(*) from sites) = 2, '직원1은 배정 현장 2곳만 보임';
  assert (select count(*) from clients) = 2, '직원1은 배정 고객사 2곳만 보임';
  assert (select count(*) from issues) = 0, '직원은 이슈 표를 볼 수 없음';
  assert (select count(*) from notification_outbox) = 0, '직원은 알림 대기열을 볼 수 없음';
  -- 작업 상태를 직접 바꿀 수 없음 (RLS 로 0건)
  update jobs set status = 'submitted' where id = (select job_a from ids);
  get diagnostics n = row_count;
  assert n = 0, '직원은 jobs 를 직접 수정할 수 없음';
  -- 체크인 전에는 체크리스트를 체크할 수 없음
  update job_checks set checked = true where job_id = (select job_a from ids);
  get diagnostics n = row_count;
  assert n = 0, '체크인 전 체크 불가';
end $$;

-- 체크리스트 문구 변경 시도 → 열 권한 없음
do $$ begin
  begin
    update job_checks set label = '변조' where job_id = (select job_a from ids);
    assert false, '문구 변경이 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
end $$;

-- 체크인 → 20분 지각 → 주의 이슈 생성
do $$
declare j jobs;
begin
  j := check_in((select job_a from ids));
  assert j.status = 'in_progress' and j.checked_in_at is not null, '체크인 기록';
  assert j.late_minutes between 19 and 21, '지각 20분 계산: ' || j.late_minutes;
  begin
    perform check_in((select job_a from ids));
    assert false, '중복 체크인이 허용되면 안 됨';
  exception when raise_exception then null;
  end;
end $$;

-- 기준 미달 상태로 전송 → 거부
do $$ begin
  begin
    perform submit_job((select job_a from ids), '메모');
    assert false, '기준 미달 전송이 허용되면 안 됨';
  exception when raise_exception then
    null;
  end;
end $$;

-- 체크·사진 입력
do $$
declare n int;
begin
  update job_checks set checked = true where job_id = (select job_a from ids);
  get diagnostics n = row_count;
  assert n = 5, '체크 5건';
  assert (select bool_and(checked_at is not null) from job_checks where job_id = (select job_a from ids)), '체크 시각 서버 기록';

  insert into job_photos (job_id, phase, storage_path) values
    ((select job_a from ids), 'before', (select job_a from ids) || '/b1.jpg'),
    ((select job_a from ids), 'after',  (select job_a from ids) || '/a1.jpg'),
    ((select job_a from ids), 'after',  (select job_a from ids) || '/a2.jpg');
  insert into storage.objects (bucket_id, name) values ('job-photos', (select job_a from ids) || '/b1.jpg');

  -- 다른 사람 작업·경로에는 업로드 불가
  begin
    insert into job_photos (job_id, phase, storage_path)
    values ((select job_c from ids), 'after', (select job_c from ids) || '/x.jpg');
    assert false, '타인 작업 사진 등록이 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
  begin
    insert into storage.objects (bucket_id, name) values ('job-photos', (select job_c from ids) || '/x.jpg');
    assert false, '타인 작업 폴더 업로드가 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
  begin
    insert into storage.objects (bucket_id, name) values ('job-photos', 'not-a-uuid/x.jpg');
    assert false, '잘못된 경로 업로드가 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
end $$;

-- 고객A: 전송 전에는 작업 행은 보이지만 사진·체크리스트는 안 보임
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000004';
do $$ begin
  assert (select count(*) from jobs) = 1, '고객A는 자기 현장 작업 1건';
  assert (select count(*) from job_checks) = 0, '전송 전 체크리스트 비공개';
  assert (select count(*) from job_photos) = 0, '전송 전 사진 비공개';
  assert (select count(*) from storage.objects) = 0, '전송 전 사진 파일 비공개';
end $$;

-- 직원1: 보고 전송
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000002';
do $$
declare j jobs; n int;
begin
  j := submit_job((select job_a from ids), '  회의실 의자 1개 파손 확인  ');
  assert j.status = 'submitted' and j.judgement = 'warning', '20분 지각 → 주의 판정';
  assert j.memo = '회의실 의자 1개 파손 확인', '메모 공백 정리';
  -- 전송 후에는 수정 불가
  update job_checks set checked = false where job_id = (select job_a from ids);
  get diagnostics n = row_count;
  assert n = 0, '전송 후 체크 변경 불가';
end $$;

-- 직원2는 직원1 작업에 체크인할 수 없음
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000003';
do $$ begin
  assert (select count(*) from jobs) = 1, '직원2는 본인 작업 1건';
  begin
    perform check_in((select job_b from ids));
    assert false, '타인 작업 체크인이 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
end $$;

-- ───────── 고객 ─────────
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000004';
do $$ begin
  assert (select count(*) from job_checks) = 5, '전송 후 고객A 체크리스트 열람';
  assert (select count(*) from job_photos) = 3, '전송 후 고객A 사진 정보 열람';
  assert (select count(*) from storage.objects) = 1, '전송 후 고객A 사진 파일 열람';
  assert (select count(*) from clients) = 1, '고객A는 자기 고객사만';
  assert (select count(*) from sites) = 1, '고객A는 자기 현장만';
  assert (select count(*) from profiles) = 1, '고객A는 자기 프로필만';
  assert (select staff_name from v_job_board) = '직원1', '보고서에 직원 이름 표시';
  -- 다른 고객사 명의로 요청을 써도 서버가 자기 고객사로 고정
  insert into requests (client_id, site_id, body)
  values ('20000000-0000-0000-0000-00000000000b', '30000000-0000-0000-0000-00000000000a', '회의실 의자 교체 가능할까요?');
  assert (select client_id from requests) = '20000000-0000-0000-0000-00000000000a', '요청 고객사 고정';
  -- 다른 고객사 현장으로는 요청 불가
  begin
    insert into requests (site_id, body) values ('30000000-0000-0000-0000-00000000000b', '남의 현장');
    assert false, '타 고객사 현장 요청이 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
end $$;

set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000005';
do $$ begin
  assert (select count(*) from jobs) = 1, '고객B는 자기 작업 1건';
  assert (select count(*) from job_photos) = 0, '고객B는 고객A 사진을 볼 수 없음';
  assert (select count(*) from storage.objects) = 0, '고객B는 고객A 사진 파일을 볼 수 없음';
  assert (select count(*) from requests) = 0, '고객B는 고객A 요청을 볼 수 없음';
  assert (select count(*) from v_job_board where client_name = '고객사 A') = 0, '대시보드 뷰에도 RLS 적용';
end $$;

-- ───────── 본사 ─────────
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000001';
do $$
declare r requests;
begin
  assert (select count(*) from v_job_board) = 3, '본사는 전체 작업';
  assert (select count(*) from issues where kind = 'late_checkin' and severity = 'warning') = 1, '지각 이슈 1건';
  assert (select count(*) from notification_outbox where client_id = '20000000-0000-0000-0000-00000000000a') = 1,
         '고객A 알림톡 대기열 1건';
  r := answer_request((select id from requests), '다음 방문 시 교체하겠습니다.',
                      'a0000000-0000-0000-0000-000000000002', '고객사 A 회의실 의자 교체 준비');
  assert r.status = 'answered' and r.answered_at is not null, '답변 완료 처리';
end $$;

-- 고객A: 답변은 보이고 직원 전달 내용은 안 보임
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000004';
do $$ begin
  assert (select count(*) from request_messages) = 1, '고객A는 공개 답변 1건만';
  assert (select body from request_messages) = '다음 방문 시 교체하겠습니다.', '답변 내용';
end $$;

-- 직원1: 전달받은 내용 확인
set request.jwt.claim.sub = 'a0000000-0000-0000-0000-000000000002';
do $$ begin
  assert (select count(*) from request_messages) = 1, '직원1은 전달 내용 1건';
  assert (select count(*) from requests) = 1, '직원1은 전달받은 요청 열람';
end $$;

-- 비로그인: 아무것도 못 봄
reset role;
set role anon;
set request.jwt.claim.sub = '';
do $$ begin
  begin
    perform count(*) from jobs;
    assert false, '비로그인 조회가 허용되면 안 됨';
  exception when insufficient_privilege then null;
  end;
end $$;

-- ───────── 자동 판정 (스케줄러 = 관리자 권한) ─────────
reset role;
do $$ begin
  assert evaluate_operations() = 1, '작업 C 미체크인 이상 1건';
  assert evaluate_operations() = 0, '재실행 시 중복 없음';
  assert (select severity from issues where kind = 'no_checkin') = 'critical', '미체크인 = 이상';
end $$;

\echo '모든 시험 통과'
