# 이안클린 현장 보고 (직원용 웹앱)

Next.js 15 + Supabase 로 만든 현장 직원 화면입니다. 휴대폰 브라우저에서 열거나, 홈 화면에 추가해 앱처럼 쓸 수 있습니다(PWA).

## 화면
| 주소 | 내용 |
|---|---|
| `/login` | 이메일·비밀번호 로그인. 직원 계정이 아니면 로그인되지 않음 |
| `/staff` | 오늘 일정, 완료·남은 현장 수, 본사 공지, 본사가 전달한 고객 요청 |
| `/staff/jobs/[id]` | 도착 체크인 → 체크리스트 → 작업 전·후 사진 → 특이사항 → 보고 전송 |

## 동작 방식
- **체크인과 보고 전송**은 DB 함수(`check_in`, `submit_job`)를 호출합니다. 시각은 서버가 기록합니다.
- **체크리스트**는 누르는 즉시 저장됩니다. 저장에 실패하면 화면에서 원래 상태로 되돌리고 오류를 표시합니다.
- **사진**
  - 휴대폰 카메라나 앨범에서 고르면 긴 변 1600px JPEG로 줄인 뒤 올립니다. 시험에서는 2.2~2.7MB 원본이 330~430KB가 되었습니다.
  - 저장 경로는 `job-photos/{작업ID}/` 이고, 보고 전송 전까지는 삭제할 수 있습니다.
- **특이사항 메모**는 전송 전까지 휴대폰에 임시 저장합니다. 화면을 닫아도 남아 있습니다.
- **보고 기준**에 못 미치면 전송 버튼이 꺼지고, 빠진 항목을 화면에 표시합니다. 서버도 같은 기준으로 한 번 더 검사합니다.

## 실행
```bash
npm install
cp .env.local.example .env.local   # Supabase URL 과 anon 키 입력
npm run dev                        # http://localhost:3000
```

## 로컬 시험 환경 (Docker 없이)
`../dev/start-local.sh`를 실행하면 다음을 띄웁니다.
- PostgreSQL에 마이그레이션과 샘플 데이터를 넣은 DB
- PostgREST: Supabase가 내부적으로 쓰는 것과 같은 REST 서버
- 대체 서버: 로그인과 사진 저장만 흉내 냄

```bash
POSTGREST=/경로/postgrest bash ../dev/start-local.sh
```

실행하면 출력되는 `NEXT_PUBLIC_SUPABASE_ANON_KEY`를 `.env.local`에 넣고, `NEXT_PUBLIC_SUPABASE_URL=http://localhost:54321`로 설정합니다. 시험 계정은 `staff1@ian.test` / `demo1234`입니다.

### 화면 흐름 자동 시험
```bash
node e2e/staff-flow.mjs http://localhost:3000 <사진폴더> [스크린샷폴더]
```

사진 폴더에는 `ph_before.jpg`, `ph_after1.jpg`, `ph_after2.jpg`, `ph_extra.jpg`가 있어야 합니다. 시험은 iPhone 13 화면 크기로 19개 항목을 확인합니다.
- 로그인
- 다른 직원 작업 차단
- 체크인
- 체크리스트
- 사진 업로드·삭제
- 기준 미달 시 전송 차단
- 전송
- 새로고침 후 유지

## 아직 없는 것
- 전파가 없을 때 임시 저장했다가 나중에 전송하는 기능 (지금은 업로드 실패 시 다시 시도해야 함)
- 푸시 알림 (본사 전달 내용은 홈 화면을 열어야 보임)
- 비밀번호 재설정 화면
- 실제 Supabase 프로젝트와 실제 휴대폰에서의 시험
