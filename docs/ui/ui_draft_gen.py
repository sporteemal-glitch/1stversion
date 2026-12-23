import json,datetime
R='project/'
HEAD='''<!doctype html>
<html lang="ko">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Noto+Sans+KR:wght@400;500;700;800&display=swap" rel="stylesheet">
<style>
body{{margin:0}}
a{{color:#1F7A4D;text-decoration:none}}a:hover{{color:#155C39}}
</style>
</helmet>
<div style="width: 390px; height: 844px; box-sizing: border-box; background: #F4F6F3; font-family: 'Noto Sans KR', sans-serif; color: #14201A; position: relative; overflow: hidden; display: flex; flex-direction: column">
'''
def TAIL(active):
    tabs=[("홈","Main.dc.html",'<path d="M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>'),
          ("연습","Setup.dc.html",'<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3"/>'),
          ("기록","Progress.dc.html",'<path d="M4 20V10M10 20V4M16 20v-7M22 20H2"/>'),
          ("코치","Coach.dc.html",'<path d="M4 5h16v11H9l-5 4z"/>')]
    s='<nav aria-label="하단 메뉴" style="position: absolute; left: 0; right: 0; bottom: 0; height: 76px; background: #FFFFFF; border-top: 1px solid #E1E6DF; display: flex; justify-content: space-around; align-items: center; padding-bottom: 12px; box-sizing: border-box">\n'
    for n,h,p in tabs:
        c='#1F7A4D' if n==active else '#5E6B63'
        s+=f'<a href="{h}" style="display: flex; flex-direction: column; align-items: center; gap: 2px; min-width: 64px; min-height: 48px; justify-content: center; color: {c}; font-size: 12px; font-weight: {700 if n==active else 500}"><svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="{c}" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true">{p}</svg>{n}</a>\n'
    s+='</nav>\n'
    return s
FOOT='''</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{"$preview":{"width":390,"height":844}}'>
class Component extends DCLogic {
renderVals() { return {}; }
}
</script>
</body>
</html>
'''
def tag(): return '<span style="font-size: 11px; color: #5E6B63; background: #E6EBE4; border-radius: 999px; padding: 3px 8px">예시 데이터</span>'
def header(t,sub=None,back=None):
    b=f'<a href="{back}" aria-label="뒤로" style="width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; margin-left: -12px"><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#14201A" stroke-width="2" aria-hidden="true"><path d="M15 5l-7 7 7 7"/></svg></a>' if back else ''
    s=f'<header style="padding: 52px 20px 12px; display: flex; flex-direction: column; gap: 4px">\n<div style="display: flex; align-items: center; justify-content: space-between; gap: 8px"><div style="display: flex; align-items: center; gap: 4px">{b}<h1 style="margin: 0; font-size: 22px; font-weight: 800">{t}</h1></div>{tag()}</div>\n'
    if sub: s+=f'<p style="margin: 0; font-size: 13px; color: #5E6B63">{sub}</p>\n'
    return s+'</header>\n'
CARD='background: #FFFFFF; border-radius: 16px; padding: 16px; display: flex; flex-direction: column; gap: 10px'
BTN='display: flex; align-items: center; justify-content: center; min-height: 52px; border-radius: 14px; background: #1F7A4D; color: #FFFFFF; font-size: 16px; font-weight: 700'
BTN2='display: flex; align-items: center; justify-content: center; min-height: 48px; border-radius: 14px; background: #FFFFFF; color: #14201A; font-size: 15px; font-weight: 600; border: 1px solid #D5DCD2'
def metric(label,val,unit,note=''):
    return f'<div style="background: #F4F6F3; border-radius: 12px; padding: 12px; display: flex; flex-direction: column; gap: 2px"><span style="font-size: 12px; color: #5E6B63">{label}</span><span style="font-size: 22px; font-weight: 800">{val}<span style="font-size: 13px; font-weight: 500; color: #5E6B63"> {unit}</span></span>{f"<span style=\"font-size: 12px; color: #B4470A\">{note}</span>" if note else ""}</div>'
BODY='<main style="flex: 1; padding: 0 20px 96px; display: flex; flex-direction: column; gap: 12px; overflow: hidden">\n'
files={}
# ---------- Main: home ----------
files['Main.dc.html']=HEAD.format(title='홈')+header('오늘의 퍼팅','측정하고, 진단받고, 연습하세요')+BODY+f'''<section style="background: #14201A; color: #FFFFFF; border-radius: 20px; padding: 20px; display: flex; flex-direction: column; gap: 14px">
<div style="display: flex; align-items: center; gap: 8px; font-size: 13px; color: #B9D8C6"><span style="width: 8px; height: 8px; border-radius: 50%; background: #5BD08E"></span>촬영폰 연결됨 · 매트 정렬 확인</div>
<h2 style="margin: 0; font-size: 20px; font-weight: 800; line-height: 1.4">2m 출발 방향 연습<br>오늘 목표: 10퍼트</h2>
<a href="Setup.dc.html" style="{BTN}; background: #5BD08E; color: #0E2A1B">연습 시작</a>
</section>
<section style="{CARD}">
<div style="display: flex; justify-content: space-between; align-items: baseline"><h3 style="margin: 0; font-size: 16px; font-weight: 700">최근 진단</h3><a href="Session.dc.html" style="font-size: 13px; font-weight: 600; min-height: 44px; display: flex; align-items: center">자세히</a></div>
<p style="margin: 0; font-size: 14px; line-height: 1.6">출발 방향이 <b>오른쪽</b>으로 치우치는 경향이 있어요. 스키드 구간은 적정 범위예요.</p>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px">
{metric("출발 방향","0.8°","오른쪽")}{metric("볼 속도","1.53","m/s")}{metric("스키드","33","cm")}
</div>
</section>
<section style="{CARD}">
<h3 style="margin: 0; font-size: 16px; font-weight: 700">추천 연습</h3>
<a href="Drill.dc.html" style="display: flex; align-items: center; gap: 12px; color: #14201A; min-height: 56px">
<span style="width: 48px; height: 48px; border-radius: 12px; background: #E3F1E8; display: flex; align-items: center; justify-content: center"><svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="#1F7A4D" stroke-width="1.8" aria-hidden="true"><path d="M6 4v16M18 4v16M6 12h12"/></svg></span>
<span style="flex: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-size: 15px; font-weight: 700">게이트 드릴</span><span style="font-size: 12px; color: #5E6B63">홍영학 프로 · 10분 · 출발 방향</span></span>
<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#5E6B63" stroke-width="2" aria-hidden="true"><path d="M9 5l7 7-7 7"/></svg></a>
</section>
</main>
'''+TAIL('홈')+FOOT
# ---------- Setup ----------
def step(n,t,d,ok=True):
    c='#1F7A4D' if ok else '#8A958E'
    return f'<li style="display: flex; gap: 12px; align-items: flex-start"><span style="flex: none; width: 28px; height: 28px; border-radius: 50%; background: {"#1F7A4D" if ok else "#E1E6DF"}; color: {"#FFFFFF" if ok else "#5E6B63"}; font-size: 13px; font-weight: 700; display: flex; align-items: center; justify-content: center">{"✓" if ok else n}</span><span style="display: flex; flex-direction: column; gap: 2px"><span style="font-size: 15px; font-weight: 700">{t}</span><span style="font-size: 13px; color: #5E6B63; line-height: 1.5">{d}</span></span></li>'
files['Setup.dc.html']=HEAD.format(title='촬영 준비')+header('촬영 준비','안 쓰는 폰은 삼각대에, 결과는 내 폰에서',back='Main.dc.html')+BODY+f'''<section style="{CARD}; padding: 12px">
<div style="position: relative; width: 100%; height: 190px; border-radius: 12px; background: #3E7A52; overflow: hidden" role="img" aria-label="촬영폰 화면 미리보기: 매트 기준 표시 4개와 볼이 감지됨">
<div style="position: absolute; left: 14%; top: 14%; width: 36px; height: 36px; border: 3px solid #5BD08E; border-radius: 6px"></div>
<div style="position: absolute; right: 14%; top: 14%; width: 36px; height: 36px; border: 3px solid #5BD08E; border-radius: 6px"></div>
<div style="position: absolute; left: 10%; bottom: 12%; width: 44px; height: 44px; border: 3px solid #5BD08E; border-radius: 6px"></div>
<div style="position: absolute; right: 10%; bottom: 12%; width: 44px; height: 44px; border: 3px solid #5BD08E; border-radius: 6px"></div>
<div style="position: absolute; left: 47%; top: 45%; width: 18px; height: 18px; border-radius: 50%; background: #FFFFFF; box-shadow: 0 0 0 4px rgba(91,208,142,.6)"></div>
<span style="position: absolute; left: 10px; top: 10px; font-size: 12px; color: #FFFFFF; background: rgba(0,0,0,.45); border-radius: 6px; padding: 3px 8px">촬영폰 화면 · 240fps</span>
</div>
<p style="margin: 0; font-size: 13px; color: #1F7A4D; font-weight: 600">매트 표시 4/4 인식 · 볼 감지됨 · 조명 충분</p>
</section>
<section style="{CARD}">
<ol style="margin: 0; padding: 0; list-style: none; display: flex; flex-direction: column; gap: 14px">
{step(1,"매트 펴기","인쇄된 기준 표시가 위로, 목표 방향 화살표를 홀 쪽으로")}
{step(2,"촬영폰 거치","전용 삼각대를 매트의 삼각대 표시에 맞추고 폰을 끼우기")}
{step(3,"내 폰과 연결","촬영폰 화면의 QR을 내 폰으로 스캔")}
{step(4,"볼 놓기","매트의 볼 위치 표시에, 선을 목표 방향으로",False)}
</ol>
</section>
<a href="Result.dc.html" style="{BTN}">측정 시작</a>
</main>
'''+TAIL('연습')+FOOT
# ---------- Result ----------
files['Result.dc.html']=HEAD.format(title='퍼트 결과')+header('퍼트 #3 · 2.0m','퍼트 직후 자동 표시',back='Setup.dc.html')+BODY+f'''<section style="{CARD}">
<svg width="100%" height="150" viewBox="0 0 320 150" role="img" aria-label="볼 경로: 목표선보다 약간 오른쪽으로 출발해 홀 오른쪽 6cm에 멈춤">
<rect x="0" y="0" width="320" height="150" rx="12" fill="#E7EFE6"/>
<line x1="28" y1="75" x2="296" y2="75" stroke="#8A958E" stroke-width="1.5" stroke-dasharray="5 5"/>
<circle cx="284" cy="75" r="9" fill="#14201A"/>
<path d="M28 75 C 110 79, 200 86, 276 90" fill="none" stroke="#1F7A4D" stroke-width="3" stroke-linecap="round"/>
<line x1="90" y1="62" x2="90" y2="96" stroke="#E8590C" stroke-width="2"/>
<text x="90" y="56" text-anchor="middle" font-size="11" fill="#B4470A" font-family="Noto Sans KR">스키드 끝 33cm</text>
<circle cx="28" cy="75" r="6" fill="#FFFFFF" stroke="#14201A"/>
<circle cx="276" cy="90" r="6" fill="#FFFFFF" stroke="#14201A"/>
<text x="276" y="114" text-anchor="middle" font-size="11" fill="#14201A" font-family="Noto Sans KR">홀 오른쪽 6cm</text>
</svg>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px">
{metric("출발 방향","0.8°","오른쪽")}{metric("볼 속도","1.53","m/s")}
{metric("스키드 거리","33","cm")}{metric("굴러간 거리","2.15","m","8cm 짧음")}
</div>
</section>
<section style="{CARD}">
<h3 style="margin: 0; font-size: 16px; font-weight: 700">스트로크</h3>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px">
{metric("궤도","인-투-인","")}{metric("백스윙","15","cm")}{metric("페이스 각","1.2°","열림")}
</div>
</section>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px">
<a href="Result.dc.html" style="{BTN2}">슬로모션 보기</a>
<a href="Session.dc.html" style="{BTN}">세션 요약</a>
</div>
</main>
'''+TAIL('연습')+FOOT
# ---------- Session ----------
dots=[(18,-6),(-10,4),(24,10),(6,-14),(30,2),(-4,-8),(14,16),(22,-2),(10,6),(-16,12)]
sv=''.join(f'<circle cx="{160+x*2.2:.0f}" cy="{80+y*2.2:.0f}" r="5" fill="#1F7A4D" fill-opacity=".75"/>' for x,y in dots)
files['Session.dc.html']=HEAD.format(title='세션 요약')+header('세션 요약','2m · 10퍼트',back='Result.dc.html')+BODY+f'''<section style="{CARD}">
<svg width="100%" height="160" viewBox="0 0 320 160" role="img" aria-label="10개 퍼트가 멈춘 위치: 대부분 홀 오른쪽에 모임">
<rect x="0" y="0" width="320" height="160" rx="12" fill="#E7EFE6"/>
<circle cx="160" cy="80" r="55" fill="none" stroke="#C9D6C6" stroke-dasharray="4 4"/>
<circle cx="160" cy="80" r="9" fill="#14201A"/>{sv}
<text x="160" y="152" text-anchor="middle" font-size="11" fill="#5E6B63" font-family="Noto Sans KR">점선 원: 홀 반경 1m</text>
</svg>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px">
{metric("홀인","4","/10")}{metric("방향 편차","±0.9","°")}{metric("거리 편차","±14","cm")}
</div>
</section>
<section style="{CARD}">
<h3 style="margin: 0; font-size: 16px; font-weight: 700">진단</h3>
<ul style="margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 6px; font-size: 14px; line-height: 1.55">
<li>출발 방향이 평균 <b>0.8° 오른쪽</b>. 임팩트 때 페이스가 열리는 경향</li>
<li>거리 편차는 양호. 스키드 거리 일정(31~35cm)</li>
</ul>
</section>
<a href="Drill.dc.html" style="{BTN}">추천 연습: 게이트 드릴</a>
</main>
'''+TAIL('연습')+FOOT
# ---------- Drill ----------
files['Drill.dc.html']=HEAD.format(title='연습 콘텐츠')+header('게이트 드릴','홍영학 프로 · 출발 방향 교정',back='Session.dc.html')+BODY+f'''<div data-picture-slot style="width: 100%; aspect-ratio: 16 / 9; border-radius: 16px; background: #DCE6D9; display: flex; align-items: center; justify-content: center; font-size: 13px; color: #5E6B63">드릴 영상 (홍영학 프로)</div>
<section style="{CARD}">
<h3 style="margin: 0; font-size: 16px; font-weight: 700">방법</h3>
<ol style="margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 6px; font-size: 14px; line-height: 1.55">
<li>[홍영학 프로가 작성할 드릴 설명 1]</li>
<li>[드릴 설명 2]</li>
<li>[드릴 설명 3]</li>
</ol>
</section>
<section style="{CARD}">
<h3 style="margin: 0; font-size: 16px; font-weight: 700">통과 기준</h3>
<p style="margin: 0; font-size: 14px; line-height: 1.55">10퍼트 중 8개가 출발 방향 <b>±0.5°</b> 이내. 앱이 퍼트마다 자동 판정합니다.</p>
<div style="display: flex; gap: 6px" aria-label="진행: 10개 중 3개 통과">
<span style="flex: 1; height: 8px; border-radius: 4px; background: #1F7A4D"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #1F7A4D"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #1F7A4D"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span><span style="flex: 1; height: 8px; border-radius: 4px; background: #D5DCD2"></span>
</div>
</section>
<a href="Setup.dc.html" style="{BTN}">이 드릴로 측정 시작</a>
</main>
'''+TAIL('연습')+FOOT
# ---------- Progress ----------
wk=[1.6,1.4,1.3,1.1,0.9,0.8]
bars=''.join(f'<rect x="{30+i*48}" y="{130-v*60:.0f}" width="28" height="{v*60:.0f}" rx="5" fill="{"#1F7A4D" if i==5 else "#9CC7AE"}"/><text x="{44+i*48}" y="148" text-anchor="middle" font-size="11" fill="#5E6B63" font-family="Noto Sans KR">{i+1}주</text>' for i,v in enumerate(wk))
files['Progress.dc.html']=HEAD.format(title='기록')+header('나의 변화','최근 6주')+BODY+f'''<section style="{CARD}">
<div style="display: flex; justify-content: space-between; align-items: baseline"><h3 style="margin: 0; font-size: 16px; font-weight: 700">출발 방향 편차</h3><span style="font-size: 13px; color: #1F7A4D; font-weight: 700">1.6° → 0.8°</span></div>
<svg width="100%" height="156" viewBox="0 0 320 156" role="img" aria-label="주별 출발 방향 편차가 1.6도에서 0.8도로 줄어듦">{bars}</svg>
</section>
<section style="{CARD}">
<h3 style="margin: 0; font-size: 16px; font-weight: 700">항목별</h3>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px">
{metric("2m 홀인율","40","%")}{metric("거리 편차","±14","cm")}{metric("이번 달 퍼트","420","회")}{metric("완료 드릴","6","개")}
</div>
</section>
<a href="Coach.dc.html" style="{BTN2}">코치에게 기록 공유</a>
</main>
'''+TAIL('기록')+FOOT
# ---------- Coach ----------
def msg(who,t,me=False):
    return f'<div style="align-self: {"flex-end" if me else "flex-start"}; max-width: 82%; background: {"#1F7A4D" if me else "#FFFFFF"}; color: {"#FFFFFF" if me else "#14201A"}; border-radius: 14px; padding: 10px 12px; display: flex; flex-direction: column; gap: 4px"><span style="font-size: 11px; opacity: .8">{who}</span><span style="font-size: 14px; line-height: 1.5">{t}</span></div>'
files['Coach.dc.html']=HEAD.format(title='코치')+header('홍영학 프로','레슨 코치 · 기록 공유 중')+BODY+f'''<section style="{CARD}; flex-direction: row; align-items: center; gap: 12px">
<span style="width: 44px; height: 44px; border-radius: 12px; background: #E3F1E8; display: flex; align-items: center; justify-content: center"><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#1F7A4D" stroke-width="1.8" aria-hidden="true"><path d="M4 20V10M10 20V4M16 20v-7"/></svg></span>
<span style="flex: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-size: 14px; font-weight: 700">12/23 세션 공유됨</span><span style="font-size: 12px; color: #5E6B63">2m · 10퍼트 · 슬로모션 3개</span></span>
</section>
<div style="display: flex; flex-direction: column; gap: 8px; flex: 1">
{msg("나","오른쪽으로 계속 빠지는데 원인이 뭘까요?",True)}
{msg("홍영학 프로","3번 퍼트 영상 보면 임팩트 때 페이스가 1.2° 열려요. 게이트 드릴을 이번 주 3회 해 보세요.")}
{msg("홍영학 프로","과제: 게이트 드릴 10퍼트 × 3회")}
</div>
<div style="display: flex; gap: 8px">
<label for="coachMsg" style="position: absolute; left: -9999px">메시지</label>
<input id="coachMsg" placeholder="메시지 입력" style="flex: 1; min-height: 48px; border-radius: 14px; border: 1px solid #D5DCD2; padding: 0 14px; font-size: 14px; font-family: inherit">
<button type="button" style="min-width: 64px; min-height: 48px; border: 0; border-radius: 14px; background: #1F7A4D; color: #FFFFFF; font-size: 14px; font-weight: 700; font-family: inherit">보내기</button>
</div>
</main>
'''+TAIL('코치')+FOOT
order=['Main.dc.html','Setup.dc.html','Result.dc.html','Session.dc.html','Drill.dc.html','Progress.dc.html','Coach.dc.html']
titles=['홈','촬영 준비','퍼트 결과','세션 요약·진단','연습 콘텐츠','기록·프로그레스','코치 소통']
for k,v in files.items(): open(R+k,'w').write(v)
canvas={"v":3,"createdOnFiles":{"v":1,"at":datetime.datetime.utcnow().strftime('%Y-%m-%dT%H:%M:%SZ')},"title":"퍼팅 분석 앱 UI 초안","launch":{"view":"canvas"},"pages":[],
 "boards":{f:{"x":i*470,"y":0,"w":390,"h":844,"title":titles[i],"is_interactive":True} for i,f in enumerate(order)},
 "order":order,
 "notes":{"t1":{"x":0,"y":-300,"text":"퍼팅 분석 앱 UI 초안: 측정 → 진단 → 연습 → 기록 → 코치","kind":"title1","maxW":3200},
          "n1":{"x":3330,"y":-60,"w":300,"text":"흐름: 홈 → 촬영 준비(촬영폰 연결) → 퍼트 결과(퍼트 직후 내 폰) → 세션 요약·진단 → 연습 콘텐츠(홍영학) → 기록 → 코치 소통.\n수치는 화면 예시이며 12/23 스튜디오 측정값 일부를 사용.","fill":"yellow" }},
 "designSystems":[]}
canvas["notes"]["n1"]["fill"]="orange"
json.dump(canvas,open(R+'canvas.json','w'),ensure_ascii=False,indent=1)
print({k:len(v) for k,v in files.items()})
