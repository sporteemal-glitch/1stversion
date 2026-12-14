# 오버헤드 퍼팅 측정 모델 (v0.1)

위에서 내려 찍은 고속 영상 1개를 받아 퍼트 1회의 측정값(JSON)을 계산합니다.

## 처리 순서

| 단계 | 모듈 | 내용 |
|---|---|---|
| 1. 시간축 검사 | `putt_model/video.py` | 프레임별 타임스탬프로 실제 fps, 누락·중복 프레임 확인. 슬로모션 파일은 `--capture-fps`로 실제 촬영 시간 복원. 100 fps 미만이면 분석 중단 |
| 2. 매트 보정 | `putt_model/calib.py` | 첫 0.3초 프레임에서 ArUco 마커 4개 검출 → 모서리 중앙값 → 영상↔매트(mm) 변환. 볼 중심 높이(21.3 mm) 시차 보정 |
| 3. 볼 검출 | `putt_model/detect.py` | 백색도(min(B,G,R)) 영상, 움직이지 않는 흰 물체 제외, 어드레스 위치의 정지 볼 탐색 |
| 4. 추적 | `putt_model/detect.py` | 어드레스 위치부터 속도 예측 + 탐색창으로 프레임마다 추적 |
| 5. 지표 | `putt_model/metrics.py` | 출발 방향, 출발 속도, 최종 위치(홀 기준 길이·좌우), 총 거리, 홀인 여부, 홀 앞 가장자리 진입 속도, 굴림 감속도·스팀프(실험) |

좌표계: 매트 위 mm, x = 볼에서 홀 방향, y = 왼쪽. 방향 각도는 오른쪽이 +.

## 실행

```bash
pip install -r requirements.txt
```

```bash
python -m putt_model.analyze putt.mp4 --setup setup.json --out result.json --overlay overlay.mp4
```

- `setup.json`: 마커 4개의 중심 위치(mm)와 크기, 홀 위치, 카메라 높이. 예시는 `examples/setup_example.json`.
- 마커 출력: `docs/촬영키트/마커_ID0-3_100mm_A4.pdf` (또는 `python -m tools.make_markers`). 배치 예시: `examples/setup_layout_A.json`, `setup_layout_B.json`.
- 렌즈 보정: `python -m tools.calib_lens board.mov --out lens.json` → 결과를 `setup.json`의 `intrinsics`에 넣음. 체커보드: `docs/촬영키트/체커보드_A4_25mm.pdf`.

## 검증

- 단위 테스트: `python -m pytest -q tests`
- 합성 영상 평가: `python -m eval.run_synth --out OUT --n 24 --jobs 4`
  - `synth/generate.py`가 정답을 아는 합성 퍼트 영상을 만듭니다. 스키드→롤 물리, 렌즈 왜곡, 카메라 기울기, 노출 블러, 노이즈, 조명 깜빡임, 임팩트 직후 가림, 퍼터·신발 포함.
  - 합성 영상 결과는 알고리즘 오류 확인용입니다. 실제 정확도는 실촬영과 퀸틱 동시 측정으로 판정합니다.

## 현재 제한

- 실내 평탄 매트, 퍼트 1~2.5 m, 볼 1개 기준.
- 스키드/롤 전환 지점은 측정하지 않습니다(위에서는 회전이 보이지 않음).
- 실촬영 영상으로는 아직 검증하지 않았습니다.
- 폰 기종별 렌즈 보정값(`setup.json`의 `intrinsics`: K, dist)을 넣으면 거리 편향이 줄어듭니다(합성 평가 0.7% → 0.3%).
- 2.5 m 퍼트는 마커 4개가 모두 화면에 들어오도록 카메라를 약 2.6 m 이상에 설치합니다.

합성 평가 결과: `docs/측정모델_v0.1_합성영상평가.md`
