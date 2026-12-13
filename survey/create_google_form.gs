/**
 * 레슨프로 대상 퍼팅 분석 솔루션 시장성 검증 설문 — 구글폼 자동 생성 스크립트
 *
 * 사용법
 * 1. https://script.google.com 에서 "새 프로젝트"를 엽니다.
 * 2. 이 파일 내용 전체를 붙여넣고 저장합니다.
 * 3. 함수 목록에서 createSurvey 를 선택하고 "실행"을 누릅니다.
 *    (처음 실행 시 Google 계정 권한 승인 창이 뜹니다: 내 드라이브에 설문지 생성 권한)
 * 4. 실행 로그(보기 → 로그)에 편집 URL과 응답 URL이 출력됩니다.
 *    설문지는 내 드라이브 루트에 생성됩니다.
 */
function createSurvey() {
  const form = FormApp.create('레슨프로 대상 퍼팅 분석 솔루션 시장성 검증 설문');
  form.setDescription(
    '안녕하세요. 저희는 골프 레슨프로를 위한 퍼팅 분석 도구를 준비하고 있습니다. ' +
    '현재 퍼팅 레슨을 어떻게 하고 계신지, 어떤 도구가 필요하신지 여쭙고자 합니다. ' +
    '응답에는 약 8~10분이 걸리며, 응답 내용은 제품 기획에만 사용됩니다. ' +
    '응답을 마치신 분께는 커피 쿠폰을 드립니다.'
  );
  form.setProgressBar(true);
  form.setCollectEmail(false);
  form.setAllowResponseEdits(false);
  form.setConfirmationMessage('응답해 주셔서 감사합니다. 커피 쿠폰은 연락처를 남겨주신 분께 순차 발송됩니다.');

  const OTHER = true;
  const mc = (title, choices, req, other) => {
    const q = form.addMultipleChoiceItem().setTitle(title).setChoiceValues(choices).setRequired(!!req);
    if (other) q.showOtherOption(true);
    return q;
  };
  const cb = (title, choices, req, other) => {
    const q = form.addCheckboxItem().setTitle(title).setChoiceValues(choices).setRequired(!!req);
    if (other) q.showOtherOption(true);
    return q;
  };
  const scale = (title, low, high) =>
    form.addScaleItem().setTitle(title).setBounds(1, 5).setLabels(low, high).setRequired(true);
  const won = (title) => {
    const v = FormApp.createTextValidation().requireNumberGreaterThanOrEqualTo(0)
      .setHelpText('숫자만 입력해 주세요 (예: 30000)').build();
    return form.addTextItem().setTitle(title).setHelpText('단위: 원/월, 숫자만 입력').setValidation(v).setRequired(true);
  };

  // ---------- 섹션 1: 자격 확인 ----------
  const q1 = form.addMultipleChoiceItem().setTitle('Q1. 현재 유료 골프 레슨을 하고 계십니까?').setRequired(true);
  form.addPageBreakItem().setTitle('응답자 정보');

  cb('Q2-1. 보유하신 자격을 모두 골라주세요.',
    ['KPGA 투어프로', 'KPGA 프로(준회원 포함)', 'KLPGA 정회원', 'KLPGA 준회원·티칭', '민간 자격(USGTF 등)', '자격 없음'], true, OTHER);
  mc('Q2-2. 레슨 경력은 어느 정도입니까?', ['3년 미만', '3~5년', '5~10년', '10년 이상'], true);
  cb('Q3. 주로 레슨하시는 장소는 어디입니까?',
    ['실내 연습장(스크린·타석)', '실외 연습장', '골프 아카데미·전용 스튜디오', '골프장(필드·연습 그린)', '퍼팅 전용 공간·피팅샵'], true, OTHER);

  // ---------- 섹션 2: 현재 퍼팅 레슨 방식 ----------
  form.addPageBreakItem().setTitle('현재 퍼팅 레슨 방식과 사용 도구');
  mc('Q4-1. 한 주에 레슨하시는 시간은 어느 정도입니까?', ['10시간 미만', '10~20시간', '20~30시간', '30~40시간', '40시간 이상'], true);
  mc('Q4-2. 정기 레슨 학생 수는 몇 명입니까?', ['10명 미만', '10~20명', '20~40명', '40명 이상'], true);
  mc('Q5. 전체 레슨 시간 중 퍼팅을 다루는 시간의 비율은 어느 정도입니까?', ['5% 미만', '5~10%', '10~20%', '20~30%', '30% 이상'], true);
  mc('Q6. 퍼팅만 다루는 별도 레슨(퍼팅 레슨, 퍼팅 클리닉)을 제공하십니까?',
    ['제공한다', '제공하지 않지만 수요가 있으면 제공할 의향이 있다', '제공하지 않으며 계획도 없다'], true);
  form.addTextItem().setTitle('Q6-1. (제공하시는 경우) 퍼팅 레슨 1회 가격은 얼마입니까?').setHelpText('단위: 원, 숫자만 입력')
    .setValidation(FormApp.createTextValidation().requireNumberGreaterThanOrEqualTo(0).build());
  cb('Q7. 퍼팅 레슨에서 현재 사용하시는 도구를 모두 골라주세요.',
    ['육안 관찰만', '스마트폰·태블릿 영상 촬영(일반 속도)', '스마트폰 슬로우모션 촬영',
     '정렬 도구(퍼팅 게이트, 미러, 레이저, 스트링)', '디지털 퍼팅 연습기·매트',
     '퍼팅 분석 장비: Quintic', '퍼팅 분석 장비: SAM PuttLab', '퍼팅 분석 장비: Capto', '퍼팅 분석 장비: Exputt',
     '프로젝션 퍼팅 시스템: 투어펏', '프로젝션 퍼팅 시스템: PuttView', '스윙 분석 앱(V1, OnForm 등)'], true, OTHER);
  cb('Q8-1. 레슨 영상을 촬영할 때 주로 쓰는 기기를 모두 골라주세요.',
    ['아이폰', '갤럭시', '기타 안드로이드폰', '아이패드', '별도 카메라', '촬영하지 않음'], true);
  mc('Q8-2. 퍼팅 레슨 중 얼마나 자주 촬영하십니까?', ['거의 매번', '절반 정도', '가끔', '거의 안 함'], true);
  cb('Q9. 레슨 후 학생에게 레슨 내용을 어떻게 전달하십니까?',
    ['레슨 중 구두로만 설명', '촬영 영상을 메신저(카카오톡 등)로 전송', '영상에 선·각도를 그려서 전송',
     '문서·이미지 리포트 전송', '레슨 관리 앱 사용', '따로 전달하지 않음'], true, OTHER);
  mc('Q10. 레슨용 분석 장비를 직접 구매하신 적이 있습니까?',
    ['있다: 100만 원 미만', '있다: 100~500만 원', '있다: 500~1,000만 원', '있다: 1,000만 원 이상',
     '소속 기관(아카데미·연습장)의 장비를 사용한다', '없다'], true);
  form.addTextItem().setTitle('Q10-1. (구매하신 경우) 장비 이름을 적어주세요.');

  // ---------- 섹션 3: 문제점과 니즈 ----------
  form.addPageBreakItem().setTitle('문제점과 니즈');
  const q11 = cb('Q11. 퍼팅 레슨을 할 때 가장 어려운 점을 최대 3개 골라주세요.',
    ['학생이 실제 출발 방향을 자기 눈으로 확인하지 못한다', '거리감(볼 속도)을 객관적으로 보여줄 방법이 없다',
     '스트로크 문제(페이스·패스)와 볼 결과를 연결해 설명하기 어렵다', '레슨 전후 변화를 수치로 보여주기 어렵다',
     '학생이 레슨 후 혼자 연습할 때 기준이 없다', '분석 장비가 비싸거나 설치 공간이 없다', '퍼팅 레슨 자체의 수요가 적다'], true, OTHER);
  q11.setValidation(FormApp.createCheckboxValidation().requireSelectAtMost(3).setHelpText('최대 3개까지 선택해 주세요').build());
  scale('Q12. 레슨 내용을 영상·데이터로 정리해 학생에게 보내는 것이 재등록이나 레슨 만족도에 얼마나 영향을 준다고 보십니까?',
    '전혀 영향 없음', '매우 큰 영향');
  cb('Q13. 퍼팅 분석 장비를 도입하지 않았거나 망설인 이유는 무엇입니까?',
    ['가격이 비싸다', '설치 공간·천장 높이 등 공간 제약', 'PC·모니터 등 부대 장비가 필요하다', '셋업과 사용이 번거롭다',
     '레슨 시간 안에 활용하기 어렵다', '데이터가 학생에게 너무 어렵다', '퍼팅 레슨 수요 대비 투자 회수가 어렵다', '이미 도입했다'], true, OTHER);

  // ---------- 섹션 4: 솔루션 콘셉트 ----------
  form.addPageBreakItem().setTitle('솔루션 콘셉트와 반응').setHelpText(
    '프로님이 가진 스마트폰을 전용 거치대에 올려 퍼팅 라인 위 2.5~3m 높이에서 촬영합니다. ' +
    '별도 카메라나 PC 없이 앱이 볼의 굴러가는 전 구간을 추적해, 퍼팅 직후 다음 결과를 보여줍니다.\n\n' +
    '• 출발 방향(홀·타깃 기준 각도), 볼 속도, 홀 도달 속도, 최종 위치\n' +
    '• 미끄러지는 구간과 굴러가는 구간의 거리\n' +
    '• 볼 궤적을 그려 넣은 영상, 이상적인 궤적과의 비교\n' +
    '• 학생별 기록 누적, 카카오톡으로 보낼 수 있는 영상·리포트\n\n' +
    '실내와 실외 그린 모두에서 쓸 수 있고, 설치는 5분 이내를 목표로 합니다.');
  // 거치대 목업·결과 화면 이미지가 준비되면 아래 주석을 풀고 이미지 URL을 넣으세요.
  // form.addImageItem().setTitle('거치대 목업').setImage(UrlFetchApp.fetch('https://...'));
  form.addGridItem().setTitle('Q14. 다음 결과가 퍼팅 레슨에 얼마나 유용할지 평가해 주세요. (1 전혀 필요 없음 ~ 5 매우 필요)')
    .setRows(['출발 방향(각도)', '볼 속도와 홀 도달 속도', '최종 위치와 분산(모임)', '미끄러짐·구름 구간',
      '궤적 오버레이 영상', '이상적인 궤적과 비교', '학생별 기록 누적과 추이', '퍼터 페이스각·패스(추후 기능)'])
    .setColumns(['1', '2', '3', '4', '5'])
    .setRequired(true);
  mc('Q15. 이 도구가 있다면 퍼팅 레슨에 얼마나 자주 사용하시겠습니까?',
    ['거의 모든 퍼팅 레슨에서 사용', '절반 정도의 퍼팅 레슨에서 사용', '필요할 때만 가끔 사용', '사용하지 않을 것'], true);
  cb('Q16. 학생에게 보내기에 가장 좋은 결과물 형식은 무엇입니까? (최대 2개)',
    ['궤적이 그려진 짧은 영상(10~20초)', '핵심 수치가 담긴 이미지 1장', '여러 퍼팅을 모은 세션 리포트(PDF)',
     '지난 레슨과의 비교 그래프', '학생이 직접 보는 앱·웹 페이지'], true)
    .setValidation(FormApp.createCheckboxValidation().requireSelectAtMost(2).setHelpText('최대 2개까지 선택해 주세요').build());
  cb('Q17. 이 도구를 쓸 때 가장 걸리는 점은 무엇입니까?',
    ['측정 정확도를 믿을 수 있을지', '거치대 높이(2.5~3m)와 설치 공간', '설치·보정에 걸리는 시간',
     '내 핸드폰을 거치대에 올려두는 것(발열, 배터리, 낙하)', '내 핸드폰 기종이 지원되는지',
     '퍼터 데이터 없이 볼 데이터만으로는 부족함', '학생들이 데이터에 관심이 없을 것'], true, OTHER);

  // ---------- 섹션 5: 가격과 지불 의향 ----------
  form.addPageBreakItem().setTitle('가격과 지불 의향')
    .setHelpText('Q19~Q22는 앱 월 구독료 기준입니다. 거치대 가격은 Q23에서 따로 여쭙니다.');
  mc('Q18. 어떤 결제 방식을 가장 선호하십니까?',
    ['거치대와 앱 평생 이용권 일시불', '거치대 일시불 + 앱 월 구독', '거치대 포함 월 구독(약정 기간 있음)',
     '학생 수·리포트 건수에 따른 종량제', '어떤 방식이든 비용을 지불할 의향 없음'], true);
  won('Q19. 월 구독료가 얼마부터 "너무 싸서 품질이 의심된다"고 느끼시겠습니까?');
  won('Q20. 월 구독료가 얼마이면 "저렴하다(가격 대비 좋다)"고 느끼시겠습니까?');
  won('Q21. 월 구독료가 얼마부터 "비싸지만 고려는 해 볼 만하다"고 느끼시겠습니까?');
  won('Q22. 월 구독료가 얼마부터 "너무 비싸서 쓰지 않겠다"고 느끼시겠습니까?');
  mc('Q23. 거치대(스탠드, 붐 암, 폰 홀더, 보정 마커 포함)를 따로 구매한다면 얼마까지 지불하실 의향이 있습니까?',
    ['10만 원 미만', '10~20만 원', '20~40만 원', '40~70만 원', '70만 원 이상', '거치대는 직접 마련하고 앱만 쓰고 싶다'], true);

  // ---------- 섹션 6: 후속 참여 ----------
  const pFollow = form.addPageBreakItem().setTitle('후속 참여 의향');
  const q24 = form.addMultipleChoiceItem().setTitle('Q24. 다음 중 참여하실 의향이 있는 것을 골라주세요.')
    .setHelpText('여러 개에 참여하실 경우 가장 많이 참여하는 항목을 고르고, 다음 화면에서 추가로 선택하실 수 있습니다.')
    .setRequired(true);

  // ---------- 섹션 7: 연락처 ----------
  const pContact = form.addPageBreakItem().setTitle('연락처와 개인정보 수집 동의').setHelpText(
    '수집 항목: 이름, 휴대폰 번호, 활동 지역\n' +
    '이용 목적: 인터뷰·파일럿 일정 안내, 출시 소식 발송, 커피 쿠폰 발송\n' +
    '보유 기간: 파일럿 종료 후 즉시 파기(출시 소식 신청자는 수신 거부 시까지)\n' +
    '동의하지 않으셔도 설문 응답은 유효하며, 이 경우 후속 연락은 하지 않습니다.');
  cb('Q24-1. 참여 의향이 있는 항목을 모두 골라주세요.',
    ['30분 내외 1:1 인터뷰(대면 또는 화상)', '4주간 파일럿 사용(거치대 무상 제공, 주 1회 짧은 피드백)', '출시 소식 받기'], false);
  form.addCheckboxItem().setTitle('Q25. 위 개인정보 수집·이용에 동의합니다.').setChoiceValues(['동의합니다']).setRequired(true);
  form.addTextItem().setTitle('이름').setRequired(true);
  form.addTextItem().setTitle('휴대폰 번호').setRequired(true)
    .setValidation(FormApp.createTextValidation().requireTextMatchesPattern('^01[0-9]-?[0-9]{3,4}-?[0-9]{4}$')
      .setHelpText('예: 010-1234-5678').build());
  form.addTextItem().setTitle('주 활동 지역').setRequired(true);

  // ---------- 섹션 8: 자유 의견 ----------
  const pFree = form.addPageBreakItem().setTitle('마지막 질문');
  form.addParagraphTextItem().setTitle('Q26. 퍼팅 레슨 도구에 대해 하고 싶은 말씀이 있으면 자유롭게 적어주세요.');

  // ---------- 분기 ----------
  q1.setChoices([
    q1.createChoice('예, 주 업무로 하고 있다', FormApp.PageNavigationType.CONTINUE),
    q1.createChoice('예, 부업으로 하고 있다', FormApp.PageNavigationType.CONTINUE),
    q1.createChoice('아니오', FormApp.PageNavigationType.SUBMIT),
  ]);
  q24.setChoices([
    q24.createChoice('30분 내외 1:1 인터뷰(대면 또는 화상)', pContact),
    q24.createChoice('4주간 파일럿 사용(거치대 무상 제공, 주 1회 짧은 피드백)', pContact),
    q24.createChoice('출시 소식 받기', pContact),
    q24.createChoice('참여 의향 없음', pFree),
  ]);
  pContact.setGoToPage(FormApp.PageNavigationType.CONTINUE);
  pFree.setGoToPage(FormApp.PageNavigationType.CONTINUE);

  // 응답 저장용 스프레드시트 연결
  const ss = SpreadsheetApp.create('퍼팅 분석 설문 응답');
  form.setDestination(FormApp.DestinationType.SPREADSHEET, ss.getId());

  Logger.log('편집 URL: ' + form.getEditUrl());
  Logger.log('응답 URL(배포용): ' + form.getPublishedUrl());
  Logger.log('응답 시트: ' + ss.getUrl());
}
