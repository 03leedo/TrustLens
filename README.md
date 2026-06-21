# TrustLens - 이미지 검증 리포트 앱

TrustLens는 사용자가 선택한 이미지를 여러 근거로 분석해 보여주는 Android 앱입니다. 이 앱은 부분 합성이나 부분 편집 여부를 찾아내는 포렌식 도구가 아니라, AI 생성 가능성과 웹에 이미 유통된 이미지인지 확인하고 EXIF, ELA, 이미지 품질 상태를 참고 정보로 정리해 주는 검증 보조 앱입니다.

## 주요 기능

- 갤러리 이미지 선택 및 분석
- Hive API 기반 AI 생성 가능성 분석
- Google Lens Exact Matches 기반 동일 이미지 검색
- Gemini 기반 한국어 요약 리포트
- EXIF 메타데이터 확인
- ELA 기반 압축 반응 참고 분석
- 직접 학습한 TFLite 이미지 품질 모델 적용
- Room DB 기반 분석 기록 저장/삭제(메인 최근 3건, 별도 화면 전체 조회)
- Cloudflare Worker를 통한 API secret 보호

## 앱 분석 흐름

```text
이미지 선택
  ↓
AI 생성 분석 / 동일 이미지 검색 / EXIF / ELA / 이미지 품질 분석 병렬 실행
  ↓
Gemini 요약 또는 앱 내부 fallback 리포트 생성
  ↓
Room DB 저장
  ↓
종합 리포트 / 동일 이미지 / 참고 정보 탭으로 결과 표시
```

## 결과 탭 구성

| 탭 | 내용 |
|---|---|
| 종합 리포트 | AI 생성 확률, 동일 이미지 여부, ELA 요약, 이미지 품질, Gemini 요약 |
| 동일 이미지 | Google Lens Exact Matches 결과 목록과 원문 링크 |
| 참고 정보 | ELA heatmap/overlay, 이미지 품질 상세 설명, EXIF 정보 |

## 분석 항목 설명

### AI 생성 분석

Hive AI Detection API를 사용해 이미지가 AI 생성 또는 deepfake 계열로 보이는지 확인합니다. 단, 이 값 하나만으로 원본 여부를 확정하지 않고 다른 근거와 함께 사용합니다.

### 동일 이미지 검색

SerpApi의 Google Lens Exact Matches를 사용해 웹에 같은 이미지가 있는지 확인합니다. 동일 이미지가 발견되면 직접 촬영 원본보다는 재유통 또는 재저장된 이미지일 가능성을 함께 안내합니다.

### EXIF 메타데이터

EXIF는 파일 안에 남아 있는 촬영 기기, 촬영 시간, GPS 같은 촬영 정보입니다. EXIF가 남아 있으면 직접 촬영 근거가 될 수 있지만, 메신저 전송이나 편집 과정에서 사라질 수 있으므로 EXIF 없음만으로 조작이라고 판단하지 않습니다.

### ELA

ELA는 이미지를 다시 JPEG로 저장했을 때 이미지 안의 영역들이 압축에 얼마나 다르게 반응하는지 시각화하는 참고 지표입니다.

이 앱에서 ELA의 역할은 합성 여부를 판정하는 것이 아니라 다음을 보조적으로 확인하는 것입니다.

- 이미지 안에서 영역별 압축 반응 차이가 큰지
- 재저장이나 강한 압축 흔적이 있는지
- 결과 해석 시 더 조심해서 봐야 할 위치가 있는지

밝은 영역은 “다시 확인해 볼 위치”이지 합성 또는 편집 확률이 아닙니다. AI 생성 이미지, PNG, 또는 이미 편집·합성된 뒤 하나의 새 이미지로 저장된 파일은 전체가 비슷하게 압축되어 ELA 차이가 작게 보일 수 있습니다.

### 이미지 품질 모델

앱에는 직접 학습한 TensorFlow Lite multi-label 모델이 포함되어 있습니다.
선택한 사진은 한 장 그대로 모델에 들어가지 않고, 앱에서 여러 입력으로 나눠 분석합니다.

- 전체 이미지를 224 x 224로 축소한 입력
- 중앙 crop
- 좌상단, 우상단, 좌하단, 우하단 crop
- 상단, 하단, 좌측, 우측 crop

각 구역의 결과를 합쳐 품질 저하 라벨은 가장 강하게 감지된 값을 사용합니다. 그래서 사진 중앙뿐 아니라 가장자리나 특정 구역에 있는 흐림, 저조도, 노이즈, 압축 문제도 어느 정도 반영할 수 있습니다.

| 라벨 | 의미 | 해석 영향 |
|---|---|---|
| 정상 | 뚜렷한 품질 저하 없음 | 다른 분석 결과를 비교적 안정적으로 참고 가능 |
| 흔들림/흐림 | 경계와 세부가 흐림 | 작은 글자, 물체 경계, 세부 질감을 놓칠 수 있음 |
| 노이즈 | 잡음이 많음 | AI 분석과 ELA 해석이 불안정해질 수 있음 |
| 저조도 | 최종 이미지가 어둡게 보임 | 세부 정보가 묻혀 분석 신뢰도가 낮아질 수 있음 |
| 과도한 압축 | 메신저 전송/반복 저장 흔적 가능 | 원본 질감과 압축 흔적이 사라질 수 있음 |
| 저대비 | 밝고 어두운 차이가 작음 | 물체 경계가 약해 세부 검출이 어려울 수 있음 |

## 실행 준비

GitHub에서 받은 뒤 Android Studio로 프로젝트를 열면 보통 `local.properties`의 `sdk.dir`은 자동 생성됩니다. 모든 기능을 사용하려면 `local.properties`에 아래 값을 추가합니다.

```properties
EXACT_MATCH_WORKER_URL=https://trustlens-exact-match.hero9573.workers.dev/exact-matches
GEMINI_API_KEY=본인_Gemini_API_KEY
GEMINI_MODEL=gemini-1.5-flash
HIVE_API_KEY=본인_Hive_API_KEY
HIVE_API_URL=https://api.thehive.ai/api/v3/hive/ai-generated-and-deepfake-content-detection
```

API 키가 없어도 앱 실행, ELA, EXIF, 이미지 품질 모델, 이력 저장은 동작합니다. 다만 Gemini 요약, AI 생성 분석, 동일 이미지 검색은 각각의 API 설정이 있어야 정상 동작합니다.

## Cloudflare Worker

Google Lens Exact Matches는 공개 이미지 URL이 필요하므로 앱에서 API secret을 직접 들고 호출하지 않습니다. 앱은 Cloudflare Worker에 이미지를 보내고, Worker가 Cloudinary 임시 업로드, SerpApi 검색, 임시 이미지 삭제를 처리합니다.

```text
Android 앱
  ↓
Cloudflare Worker
  ↓
Cloudinary 임시 업로드
  ↓
SerpApi Google Lens Exact Matches
  ↓
Cloudinary 임시 이미지 삭제
  ↓
Android 앱에 결과 반환
```

SerpApi와 Cloudinary secret은 Worker Secret으로 관리하며 APK에 포함하지 않습니다.

## 빌드

```powershell
.\gradlew.bat assembleDebug
```

테스트:

```powershell
.\gradlew.bat testDebugUnitTest
```

## 주의 사항

- 이 앱은 이미지 원본 여부, 부분 합성 여부, 부분 편집 여부를 법적/절대적으로 보증하지 않습니다.
- 핵심 목적은 AI 생성 가능성과 웹 유통 정보를 확인하고, EXIF/ELA/품질 정보를 참고 근거로 정리하는 것입니다.
- EXIF, ELA, AI 점수, 웹 검색 결과는 각각 한계가 있으므로 종합적으로 봐야 합니다.
- ELA는 참고용이며 합성 여부를 단독 판정하지 않습니다.
- 이미지 품질 모델은 “최종 파일에 보이는 품질”을 분석하며 실제 촬영 장소의 밝기나 카메라 설정을 직접 측정하지 않습니다.
