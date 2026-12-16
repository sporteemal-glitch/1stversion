// 직원 보고 화면 전체 흐름 시험 (휴대폰 화면 크기)
// 사용법: node e2e/staff-flow.mjs <앱 주소> <사진 폴더> [스크린샷 폴더]
//   사진 폴더에 ph_before.jpg, ph_after1.jpg, ph_after2.jpg, ph_extra.jpg 가 있어야 한다.
// 전제: dev/start-local.sh 로 샘플 데이터가 들어간 직후 상태
import { createRequire } from "node:module";
// require 는 NODE_PATH(전역 설치)도 찾는다
const { chromium, devices } = createRequire(import.meta.url)("playwright");
import path from "node:path";

const [, , BASE = "http://localhost:3100", PHOTOS = ".", SHOTS] = process.argv;
const ph = n => path.join(PHOTOS, `ph_${n}.jpg`);
const results = [];
const check = (ok, name) => { results.push([ok, name]); console.log(ok ? "  통과" : "  실패", name); if (!ok) process.exitCode = 1; };

const browser = await chromium.launch();
const ctx = await browser.newContext({ ...devices["iPhone 13"] });
const page = await ctx.newPage();
const errors = [];
page.on("pageerror", e => errors.push(e.message));
const shot = async n => SHOTS && page.screenshot({ path: path.join(SHOTS, `${n}.png`) });

// 1. 로그인 전에는 로그인 화면으로
await page.goto(`${BASE}/staff`);
await page.waitForURL(/\/login/);
check(true, "로그인 안 하면 /login 으로 이동");

// 2. 틀린 비밀번호
await page.fill("#email", "staff1@ian.test");
await page.fill("#pw", "wrong");
await page.click("button.btn");
await page.waitForSelector(".err");
check((await page.textContent(".err")).includes("맞지 않습니다"), "틀린 비밀번호 거부");
await shot("01_login");

// 3. 로그인 → 오늘 일정
await page.fill("#pw", "demo1234");
await page.click("button.btn");
await page.waitForURL(/\/staff$/);
await page.waitForSelector(".job");
check((await page.textContent(".hero h1")).includes("오늘 현장 2곳"), "본인 현장 2곳만 표시");
check(await page.isVisible("text=본사 공지"), "본사 공지 표시");
await shot("02_home");

// 4. 다른 직원 작업 주소로 직접 접근 → 차단
const otherId = process.env.OTHER_JOB_ID;
if (otherId) {
  await page.goto(`${BASE}/staff/jobs/${otherId}`);
  await page.waitForSelector("text=작업을 찾을 수 없습니다");
  check(true, "다른 직원 작업 열람 차단");
  await page.goto(`${BASE}/staff`);
  await page.waitForSelector(".job");
}

// 5. 첫 현장(고객사 A) → 체크인
await page.click(".job >> nth=0");
await page.waitForSelector("text=도착 체크인");
await shot("03_before_checkin");
await page.click(".dock button:has-text('도착 체크인')");
await page.waitForSelector(".check");
check((await page.locator(".check").count()) === 5, "체크인 후 체크리스트 5개 표시");
check(await page.isDisabled(".dock button:has-text('보고 전송')"), "기준 미달이면 전송 버튼 비활성");
check((await page.textContent(".missing")).includes("필수 체크리스트 5개"), "빠진 항목 안내");

// 6. 체크리스트 전부 체크
for (let i = 0; i < 5; i++) {
  await page.locator(".check").nth(i).click();
  await page.waitForFunction(i => document.querySelectorAll(".check.on").length > i, i);
}
check((await page.locator(".check.on").count()) === 5, "체크 5개 저장");

// 7. 사진 업로드 (원본 2~3MB → 압축)
const inputs = page.locator(".addph input");
await inputs.nth(0).setInputFiles(ph("before"));
await inputs.nth(1).setInputFiles([ph("after1"), ph("after2"), ph("extra")]);
await page.waitForFunction(() => document.querySelectorAll(".ph").length === 4 && !document.querySelector(".ph .up"), null, { timeout: 30000 });
check(true, "사진 4장 업로드 완료");
// 한 장 삭제
await page.locator(".ph button[aria-label='사진 삭제']").last().click();
await page.waitForFunction(() => document.querySelectorAll(".ph").length === 3);
check(true, "사진 삭제");
check(await page.isEnabled(".dock button:has-text('보고 전송')"), "기준 충족 시 전송 버튼 활성");

// 8. 메모 → 전송
await page.fill("textarea", "회의실 의자 1개 파손 확인");
await shot("04_ready");
await page.click(".dock button:has-text('보고 전송')");
await page.waitForSelector(".topbar .pill.submitted");
check(true, "보고 전송 → 보고 완료 상태");
await shot("05_submitted");

// 9. 새로고침 후에도 서버 데이터가 유지되는지
await page.reload();
await page.waitForSelector(".topbar .pill.submitted");
await page.waitForFunction(() => [...document.querySelectorAll(".ph img")].length === 3 &&
  [...document.querySelectorAll(".ph img")].every(i => i.complete && i.naturalWidth > 0), null, { timeout: 15000 });
check(true, "새로고침 후 사진 3장 서버에서 표시");
check((await page.locator(".check.on").count()) === 5, "새로고침 후 체크 5개 유지");
check((await page.textContent("main")).includes("회의실 의자 1개 파손 확인"), "메모 저장");
check(!(await page.isVisible(".addph")), "전송 후 사진 추가 불가");

// 10. 목록으로
await page.goto(`${BASE}/staff`);
await page.waitForSelector(".job");
check((await page.locator(".pill.submitted").count()) === 1, "목록에 보고 완료 1건");
await shot("06_home_after");

check(errors.length === 0, `브라우저 오류 없음 ${errors.join(" / ")}`);
await browser.close();
console.log(`\n${results.filter(r => r[0]).length}/${results.length} 통과`);
