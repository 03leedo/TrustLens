# SW 2026 Term Project 발표자료 구성안

앱 이름: TrustLens / 이미지 검증 리포트  
패키지명: `com.example.termproject`  
발표자료 제한: 6page 이내  
필수 구성 순서: p.1 팀원 및 역할, p.2 앱 개요, p.3~4 와이어프레임 및 구현 기능, p.5 안정성, p.6 기타 사항

---

## 1. PDF 요구사항 및 평가표 요약

### 필수 제출/구성 조건

- Activity 3개 이상 활용
- 3개 Activity 중 최소 2개 Activity 간 Intent 데이터 전달 활용
- 발표자료 PPT는 6page 이내
- PPT 순서 고정
  1. p.1 팀원 명단 및 역할 분담
  2. p.2 어플리케이션 개요
  3. p.3~4 와이어프레임 및 기본 득점 기능 구현 내용, 추가 득점 기능 구현 내용
  4. p.5 어플리케이션 안정성 확보 구현 내용
  5. p.6 기타 사항
- 위 조건이 지켜지지 않을 경우 텀프로젝트 점수 감점 가능

### 평가표 기반 구현 항목 정리

| 평가 항목 | PDF 기준 | 현재 앱 구현 내용 | 발표 시 강조 포인트 |
|---|---:|---|---|
| Coroutine | 사용 시 20점 | `lifecycleScope`, `repeatOnLifecycle`, `withContext(Dispatchers.IO)`, `async` 병렬 분석 사용 | AI/API/EXIF/ELA/ML 분석을 백그라운드에서 병렬 처리하여 UI 멈춤 방지 |
| 다운로드 매니저 | Retrofit, Volley 등 활용 시 20점 | Retrofit + OkHttp + Gson 사용 | Hive, Gemini, Cloudflare Worker API 통신 구현 |
| Jetpack Library | 1개 10점, 2개 20점, 3개 이상 30점 | RecyclerView, Fragment, ViewPager2, DrawerLayout, Room, ViewModel/Lifecycle 사용 | 화면 전환/탭/이력/상태 관리를 Jetpack 기반으로 구성 |
| 외부 APP 연동 | 갤러리 등 외부 앱 연동 시 20점 | Android Photo Picker로 갤러리 이미지 선택 | 사용자가 직접 촬영/저장한 이미지를 앱으로 가져와 분석 |
| DB | 내부/외부 DB 활용 시 30점 | Room 내부 DB에 분석 이력 저장 | 최근 분석 목록, 결과 재조회, 개별 삭제, 전체 삭제 구현 |
| API | 1개 30점, 2개 50점, 3개 이상 60점 | Hive AI Detection, Gemini, Cloudflare Worker 경유 Google Lens Exact Matches/SerpApi, Cloudinary 임시 업로드 | 외부 API 결과를 단순 점수가 아니라 근거 리포트로 통합 |
| 머신러닝 | 모델 개발 후 앱 적용 시 50점 | 직접 학습한 이미지 품질 multi-label TFLite 모델 탑재 | 흐림, 저조도, 노이즈, 과압축, 저대비 등 품질 상태 판별 |
| 안정성 | 최대 30점, 상대평가 | API 실패 처리, 임시 이미지 삭제, 파일 타입/크기 제한, DB 마이그레이션, fallback 리포트 | 데모 중 오류가 나도 앱이 멈추지 않고 상태를 표시 |
| 완성도 | 전체 완성도 평가 | 선택-분석-결과-이력까지 연결된 완성 흐름 | 최종 신뢰도 하나보다 근거 중심 리포트로 설계 |

---

## 2. PPT 페이지별 구성안

## p.1 팀원 명단 및 역할 분담

슬라이드 제목: 팀원 명단 및 역할 분담

> 아래 이름/학번은 발표 전 실제 정보로 교체하기.

| 팀원 | 학번 | 담당 역할 |
|---|---|---|
| 팀원 1: 이름 입력 | 학번 입력 | 앱 전체 구조 설계, Main/Analysis/Result Activity 구현, 갤러리 연동, RecyclerView 이력 UI, Room DB 저장/삭제 기능 |
| 팀원 2: 이름 입력 | 학번 입력 | 외부 API 연동, Cloudflare Worker 프록시 구현, Gemini 리포트 생성, 이미지 품질 TFLite 모델 학습/앱 적용, 안정성 처리 |

1인 조일 경우 예시:

| 팀원 | 학번 | 담당 역할 |
|---|---|---|
| 이름 입력 | 학번 입력 | Android 앱 UI/기능 구현, 외부 API 연동, 머신러닝 모델 학습 및 TFLite 적용, 안정성 처리, 발표자료 작성 |

발표 멘트 예시:

- 앱의 기본 화면과 이력 관리, 분석 화면, 결과 화면을 Activity 단위로 나누어 구현했습니다.
- 이미지 검증 기능은 AI 생성 탐지, 동일 이미지 검색, EXIF/ELA 참고 분석, 자체 화질 모델을 조합하여 구성했습니다.
- 단일 점수로 단정하기보다 여러 근거를 종합 리포트로 보여주는 방향으로 역할을 나누어 개발했습니다.

---

## p.2 어플리케이션 개요

슬라이드 제목: 어플리케이션 개요

### 앱 목적

TrustLens는 사용자가 선택한 이미지가 AI 생성 이미지인지, 웹에 이미 존재하는 이미지인지, 촬영 메타데이터와 품질 상태가 어떤지 종합적으로 보여주는 이미지 검증 리포트 앱입니다.

### 해결하려는 문제

- 인터넷/SNS에서 이미지가 재유통되거나 AI로 생성된 경우가 늘어남
- EXIF가 없거나 이미지가 압축되었다는 이유만으로 진위를 단정하기 어려움
- 하나의 “최종 신뢰도 점수”는 오해를 줄 수 있음
- 따라서 여러 분석 근거를 나눠 보여주고, Gemini가 짧은 자연어 요약을 생성하도록 설계

### 주요 사용자 흐름

1. 갤러리에서 이미지 선택
2. 분석 시작
3. 앱이 여러 분석을 병렬 실행
4. 결과 화면에서 3개 탭으로 확인
   - 종합 리포트
   - 동일 이미지
   - 참고 정보
5. 분석 이력은 Room DB에 저장되어 다시 확인 가능

### 핵심 결과 화면

- AI 생성 분석: Hive API 기반 AI 생성 확률
- 웹 출처 분석: Google Lens Exact Matches 기반 동일 이미지 검색
- ELA: JPEG 재압축 차이 시각화
- 이미지 품질: 자체 TFLite 모델로 흐림/저조도/노이즈 등 판별
- EXIF: 촬영 기기, 촬영 시간, GPS 존재 여부 확인
- Gemini 요약: 각 근거를 짧은 한국어 리포트로 정리

발표 멘트 예시:

- 이 앱은 이미지를 “진짜/가짜”로 단정하는 앱이 아니라, 사용자가 판단할 수 있도록 근거를 구조화해 보여주는 앱입니다.
- 특히 최종 신뢰도 점수는 제거하고, AI 생성 분석/웹 출처/EXIF/ELA/화질을 분리해 보여주도록 개선했습니다.

---

## p.3 와이어프레임 및 기본 득점 기능 구현 내용

슬라이드 제목: 와이어프레임 및 기본 기능 구현

### 와이어프레임 구성

```text
[MainActivity: 이미지 선택/최근 분석]
 ┌──────────────────────────────┐
 │ 이미지 검증 리포트             │
 │ [Drawer 메뉴]                 │
 │                              │
 │ ┌ 선택 이미지 미리보기 ┐       │
 │ │                    │       │
 │ └────────────────────┘       │
 │ [이미지 선택] [분석 시작]      │
 │                              │
 │ 최근 분석 RecyclerView        │
 │ - 썸네일 / 날짜 / 동일 이미지수 │
 │ - 삭제 버튼                   │
 └──────────────────────────────┘
```

```text
[AnalysisActivity: 분석 진행]
 ┌──────────────────────────────┐
 │ 분석 중인 이미지 미리보기       │
 │                              │
 │ ProgressBar                  │
 │ "이미지 분석 중"              │
 │ [다시 시도] - 오류 시 표시     │
 └──────────────────────────────┘
```

```text
[ResultActivity: 결과 확인]
 ┌──────────────────────────────┐
 │ 분석 결과 / 분석 시간          │
 │ 이미지 미리보기                │
 │                              │
 │ TabLayout + ViewPager2       │
 │ [종합 리포트] [동일 이미지] [참고 정보] │
 │                              │
 │ [확인]                       │
 └──────────────────────────────┘
```

### Activity 및 Intent 구현

| Activity | 역할 | Intent 데이터 전달 |
|---|---|---|
| MainActivity | 이미지 선택, 최근 분석 이력 표시, Drawer 메뉴 | 선택한 이미지 URI를 AnalysisActivity로 전달 |
| AnalysisActivity | 이미지 분석 실행, 로딩/재시도 상태 표시 | 분석 완료 후 historyId를 ResultActivity로 전달 |
| ResultActivity | 저장된 분석 결과 조회, 탭으로 결과 표시 | 전달받은 historyId로 Room DB에서 결과 조회 |

기본 요구사항 충족 내용:

- Activity 3개 이상 사용: MainActivity, AnalysisActivity, ResultActivity
- 최소 2개 Activity 간 Intent 전달 구현
  - MainActivity -> AnalysisActivity: 이미지 URI
  - AnalysisActivity -> ResultActivity: 분석 이력 ID
- 이미지 선택 전에는 분석 버튼 비활성화
- 이미지 선택 후 미리보기 표시 및 분석 시작 가능

### 기본 득점 기능 구현

| 기능 | 구현 내용 |
|---|---|
| 외부 APP 연동 | Android Photo Picker를 통해 갤러리 이미지 선택 |
| Coroutine | UI 스레드를 막지 않고 분석 작업을 `Dispatchers.IO`에서 실행 |
| 병렬 처리 | Hive, EXIF, ELA, TFLite, Google Lens 분석을 `async`로 병렬 실행 |
| 다운로드/API 매니저 | Retrofit + OkHttp로 외부 API 통신 |
| Jetpack UI | RecyclerView로 최근 이력 표시, DrawerLayout으로 메뉴 구성 |
| ViewPager 구조 | ResultActivity에서 ViewPager2 + Fragment + TabLayout으로 결과 탭 구성 |
| DB | Room에 분석 결과 저장, 재조회, 삭제, 전체 삭제 구현 |

발표 멘트 예시:

- MainActivity에서는 갤러리 앱과 연동해 이미지를 선택하고, 최근 분석 결과를 RecyclerView로 보여줍니다.
- 분석은 별도 Activity에서 진행하고, 완료되면 DB에 저장된 결과 ID를 ResultActivity로 넘겨 상세 결과를 표시합니다.
- 네트워크/API/이미지 처리 작업은 Coroutine으로 백그라운드에서 병렬 실행해 UI가 멈추지 않도록 했습니다.

---

## p.4 추가 득점 기능 구현 내용

슬라이드 제목: 추가 분석 기능 및 고급 구현

### 1. 외부 API 연동

| API/서비스 | 앱에서의 역할 | 구현 방식 |
|---|---|---|
| Hive AI Detection | 이미지의 AI 생성 가능성 분석 | Retrofit multipart 업로드 |
| Gemini API | 분석 결과를 한국어 요약 리포트로 생성 | 분석값만 prompt에 넣고 2~3문장 요약 |
| Google Lens Exact Matches / SerpApi | 웹에서 동일 이미지 출처 검색 | Cloudflare Worker 프록시를 통해 검색 |
| Cloudinary | Google Lens 검색용 임시 이미지 공개 URL 생성 | Worker 내부에서 업로드 후 검색 완료 시 삭제 |

핵심 설계:

- Google Lens Exact Matches는 공개 이미지 URL이 필요하므로 앱에서 이미지를 직접 외부 API 키와 함께 보내지 않음
- 앱 -> Cloudflare Worker -> Cloudinary 임시 업로드 -> SerpApi Google Lens -> Cloudinary 삭제 -> 앱 응답
- API 키와 secret은 앱 APK에 넣지 않고 Cloudflare Worker Secret에 보관

### 2. 머신러닝 모델 개발 및 앱 적용

직접 학습한 이미지 품질 multi-label 모델을 TFLite로 변환하여 앱에 탑재했습니다.

| 항목 | 내용 |
|---|---|
| 모델 형식 | TensorFlow Lite |
| 입력 크기 | 224 x 224 RGB |
| 출력 방식 | 독립 sigmoid multi-label |
| 라벨 | normal, blurred, noisy, low_light, overcompressed, low_contrast |
| 앱 표시명 | 정상, 흔들림/흐림, 노이즈, 저조도, 과도한 압축, 저대비 |
| 앱 내 사용 위치 | 참고 정보 탭 및 종합 리포트 |

모델 개선 내용:

- 기존 단일 라벨 방식에서 multi-label 방식으로 변경
- `저조도 + 흔들림`처럼 복합 열화가 있는 이미지도 함께 감지 가능
- LOL-v2, RealBlur-J 등 공개 데이터와 합성 열화 데이터를 조합해 학습
- 사용자 실사진 12장으로 외부 검증을 진행하여 모델의 한계와 개선점을 확인

학습 결과 요약:

| 지표 | 결과 |
|---|---:|
| known-label accuracy | 0.9383 |
| positive class macro-F1 | 0.8402 |
| fully-known exact match | 0.7744 |
| TFLite threshold decision agreement | 99.00% |

주의점:

- 이 모델은 “촬영 당시 환경”을 직접 측정하지 않음
- 최종 파일에 보이는 화질 상태를 분석함
- 예: 휴대폰 후처리로 밝아진 저조도 사진은 low_light가 낮게 나올 수 있음

### 3. 결과 리포트 구조

ResultActivity는 3개 탭으로 결과를 분리합니다.

| 탭 | 표시 내용 |
|---|---|
| 종합 리포트 | AI 생성 분석, 웹 출처 분석, ELA 요약, 이미지 품질, Gemini 요약 |
| 동일 이미지 | Google Lens Exact Matches 결과 목록, 출처명, 제목, 날짜, 링크 |
| 참고 정보 | ELA heatmap/overlay, 이미지 품질 상세 확률, EXIF 정보 |

### 4. 단일 신뢰도 제거

초기에는 최종 신뢰도를 계산하는 방향도 고려했지만, 실제 구현에서는 제거했습니다.

제거 이유:

- AI 생성 확률이 낮아도 웹에 동일 이미지가 많으면 원본성 판단이 달라질 수 있음
- EXIF가 없다고 해서 조작 이미지라고 단정할 수 없음
- ELA는 JPEG 압축 차이 참고 지표이며 합성 여부를 단독 판정할 수 없음
- 따라서 “최종 점수”보다 근거별 리포트가 더 안전하고 설명 가능함

발표 멘트 예시:

- 추가 기능의 핵심은 여러 외부 API와 자체 ML 모델을 하나의 리포트로 통합한 점입니다.
- 단순히 높은/낮은 신뢰도를 보여주는 대신, 동일 이미지가 어디서 발견됐는지, AI 생성 가능성은 어느 정도인지, 화질 상태와 EXIF는 어떤지 분리해 보여줍니다.

---

## p.5 어플리케이션 안정성 확보 구현 내용

슬라이드 제목: 어플리케이션 안정성 확보

### 1. UI 안정성

- 이미지 선택 전에는 분석 버튼 비활성화
- 분석 중에는 ProgressBar와 상태 문구 표시
- 분석 실패 시 앱 종료 대신 오류 메시지와 다시 시도 버튼 표시
- `repeatOnLifecycle`로 Activity 생명주기에 맞춰 Flow 수집
- 네트워크/이미지 처리 작업은 UI 스레드가 아닌 `Dispatchers.IO`에서 실행

### 2. API 실패 대응

- 각 API 호출은 `runCatching`으로 예외 처리
- Hive API 키가 없거나 실패하면 앱이 중단되지 않고 “Hive API 키 미설정/분석 실패” 상태 표시
- Gemini 실패 시 자체 `ReportComposer`가 fallback 리포트 생성
- Google Lens Worker 실패 시 HTTP 오류와 원인을 결과 상태에 표시
- Retrofit/OkHttp timeout 설정으로 무한 대기 방지
  - connect 20초
  - write 60초
  - read 120초
  - call 180초

### 3. 이미지 검색 프록시 안정성

Cloudflare Worker에서 다음 검증을 수행합니다.

- `POST /exact-matches`만 허용
- JPEG, PNG, WebP만 허용
- 8MB 초과 이미지 거부
- 빈 이미지 요청 거부
- SerpApi, Cloudinary API 키는 Worker Secret으로 관리
- Google Lens 검색을 위해 Cloudinary에 임시 업로드 후 검색 완료 시 삭제
- 삭제 실패 시 앱에 `cleanup_public_id`를 포함해 수동 삭제 가능하도록 전달
- 응답에 `cache-control: no-store` 적용

### 4. 개인정보/보안 고려

- SerpApi 키, Cloudinary API key/secret은 앱 APK에 포함하지 않음
- 앱에는 Worker URL만 포함
- 외부 검색용 이미지는 Worker에서 임시 업로드 후 삭제
- Cloudinary unsigned upload를 사용하지 않고 Worker의 signed upload 방식 사용
- API secret을 클라이언트 코드에 노출하지 않음

### 5. DB 안정성

- Room DB 사용
- DB version 7 적용
- 기존 분석 이력을 보존하기 위한 Migration 구현
- 분석 결과는 `AnalysisHistoryEntity`로 저장
- 최근 분석 조회, 개별 삭제, 전체 삭제 지원
- 결과 화면은 historyId 기반으로 DB에서 다시 조회하므로 Activity 재실행에도 결과 유지

### 6. 분석 결과 해석 안정성

- ELA는 “참고용”으로 표시하여 과잉 판정 방지
- EXIF 없음만으로 조작이라고 판단하지 않음
- Gemini prompt에 “직접 촬영 확률 같은 새 숫자를 만들지 말라”는 제한을 둠
- 최종 리포트 결론은 deterministic policy로 보수적으로 생성
- “원본 여부를 확정하기 어렵다”, “최초 게시물 확인 필요”처럼 단정하지 않는 문구 사용

발표 멘트 예시:

- 안정성은 단순히 앱이 안 꺼지는 것뿐 아니라, 분석 결과가 사용자를 오도하지 않게 만드는 것도 포함한다고 생각했습니다.
- 그래서 API 실패, 네트워크 지연, 임시 이미지 삭제, DB 마이그레이션, 결과 해석 문구까지 안정성 항목으로 관리했습니다.

---

## p.6 기타 사항 / 강조하고 싶은 내용 / 느낀점

슬라이드 제목: 기타 사항 및 느낀점

### 강조하고 싶은 점

1. 근거 중심 이미지 검증
   - 최종 신뢰도 하나로 판단하지 않고, 여러 근거를 분리해 제공
   - AI 생성 여부, 웹 출처, EXIF, ELA, 이미지 품질을 함께 확인

2. 실제 앱 구조와 평가 항목을 모두 반영
   - Activity 3개 이상
   - Intent 데이터 전달
   - Coroutine
   - Retrofit
   - Jetpack Library 3개 이상
   - 외부 앱 연동
   - Room DB
   - 외부 API 3개 이상
   - 자체 ML 모델 적용

3. 보안 구조 개선
   - API secret을 앱에 직접 넣지 않고 Cloudflare Worker로 분리
   - Google Lens 검색 후 임시 이미지를 삭제하는 구조 구현

4. 모델 한계까지 반영
   - 이미지 품질 모델은 “보이는 품질 상태”를 판단하며 촬영 당시 환경을 직접 보증하지 않음
   - 앱 문구에도 이 한계를 반영하여 과도한 판정을 피함

### 느낀점 예시

- 처음에는 이미지의 신뢰도를 하나의 점수로 계산하려고 했지만, 개발 과정에서 이미지 검증은 단일 점수로 단정하기 어렵다는 점을 알게 되었습니다.
- 특히 EXIF, ELA, AI 생성 확률, 웹 검색 결과는 각각 의미가 다르기 때문에, 사용자가 근거를 따로 확인할 수 있게 설계하는 것이 더 안전하다고 판단했습니다.
- 또한 API 키를 앱에 직접 넣는 방식은 보안상 위험하므로 Cloudflare Worker를 사용해 서버 측에서 secret을 관리하는 구조로 개선했습니다.
- 머신러닝 모델은 직접 학습하고 실제 사진으로 검증하면서, 학습 데이터와 실제 촬영 환경의 차이가 성능에 큰 영향을 준다는 점을 체감했습니다.

### 향후 개선 방향

- Cloudflare Worker에 rate limiting 또는 앱 인증 로직 추가
- 더 다양한 실사진 데이터로 이미지 품질 모델 개선
- 스크린샷/메신저 전송본/재저장본 감지 로직 강화
- 동일 이미지 검색 결과에서 최초 게시물 후보를 더 명확하게 표시
- 결과 화면에 사용자가 이해하기 쉬운 위험도 설명 추가

발표 마무리 멘트 예시:

- TrustLens는 이미지를 단정적으로 판별하기보다, 여러 검증 근거를 모아 사용자가 더 안전하게 판단할 수 있도록 돕는 앱입니다.
- 평가 항목 구현뿐 아니라 실제 사용 상황에서 오해를 줄이는 방향으로 구조를 정리한 점을 가장 강조하고 싶습니다.

---

# 3. 현재 앱 작동 방식 상세 정리

## 3.1 전체 동작 흐름

```text
사용자
  ↓
MainActivity
  - 갤러리 이미지 선택
  - 선택 이미지 미리보기
  - 최근 분석 이력 표시
  ↓ Intent: imageUri
AnalysisActivity
  - 분석 진행 화면
  - ViewModel을 통해 Repository 분석 시작
  ↓
AnalysisRepository
  - Hive AI Detection
  - EXIF 분석
  - ELA 분석
  - TFLite 이미지 품질 분석
  - Cloudflare Worker 동일 이미지 검색
  - Gemini 요약 리포트 생성
  ↓
Room DB 저장
  ↓ Intent: historyId
ResultActivity
  - DB에서 결과 조회
  - 종합 리포트 / 동일 이미지 / 참고 정보 탭 표시
```

## 3.2 MainActivity: 이미지 선택 및 이력 관리

주요 기능:

- Android Photo Picker로 갤러리 이미지 선택
- 선택한 이미지 URI 읽기 권한 확보
- 선택 이미지 미리보기 표시
- 분석 시작 버튼 활성화
- 최근 분석 이력을 RecyclerView로 표시
- Drawer 메뉴 제공
  - 이미지 분석 위치로 이동
  - 최근 분석 위치로 이동
  - 이력 전체 삭제
- 개별 분석 이력 삭제 가능

관련 구현:

- `ActivityResultContracts.PickVisualMedia`
- `RecyclerView`
- `DrawerLayout`
- `NavigationView`
- `MaterialAlertDialogBuilder`
- `lifecycleScope`
- `repeatOnLifecycle`

## 3.3 AnalysisActivity: 분석 진행 화면

주요 기능:

- MainActivity에서 전달받은 이미지 URI 표시
- 분석 중 ProgressBar 표시
- 오류 발생 시 다시 시도 버튼 표시
- 분석 성공 시 ResultActivity로 historyId 전달

관련 구현:

- `AnalysisViewModel`
- `StateFlow`
- `AnalysisUiState`
- `Intent extra`

## 3.4 AnalysisRepository: 분석 파이프라인

분석은 `Dispatchers.IO`에서 실행되며, 다음 작업을 `async`로 병렬 처리합니다.

| 분석 모듈 | 역할 |
|---|---|
| HiveAiDetectionClient | AI 생성 이미지 가능성 분석 |
| ExifAnalyzer | 촬영 기기, 촬영 시간, GPS 등 메타데이터 확인 |
| ElaAnalyzer | JPEG 재압축 차이 분석 및 heatmap/overlay 생성 |
| ImageConditionClassifier | 자체 TFLite 모델로 이미지 품질 상태 분석 |
| RemoteAnalysisClient | Cloudflare Worker를 통해 Google Lens Exact Matches 검색 |

분석 결과가 모두 모이면:

1. GeminiReportClient로 요약 리포트 생성 시도
2. Gemini 실패 시 ReportComposer가 fallback 리포트 생성
3. AnalysisResult 생성
4. Room DB에 저장
5. 저장된 historyId 반환

## 3.5 Hive AI Detection: AI 생성 분석

주요 기능:

- 이미지 파일을 multipart form-data로 Hive API에 업로드
- 응답 JSON에서 AI generated / not AI generated / deepfake 관련 점수 추출
- 가장 강한 AI 생성 관련 점수를 `fakeScore`로 사용
- 실패 시 앱을 중단하지 않고 상태 문구로 저장

결과 표시:

- 종합 리포트 탭에 `AI 생성 확률: n%`로 표시
- Gemini 요약 리포트의 입력 근거로 사용

## 3.6 Google Lens Exact Matches: 동일 이미지 검색

앱에서 직접 SerpApi 키를 들고 호출하지 않고 Cloudflare Worker를 경유합니다.

```text
Android 앱
  ↓ JPEG 변환/축소
Cloudflare Worker
  ↓ signed upload
Cloudinary 임시 이미지
  ↓ 공개 URL
SerpApi Google Lens Exact Matches
  ↓ 결과 반환
Cloudinary 임시 이미지 삭제
  ↓
Android 앱에 exact matches 반환
```

앱 측 처리:

- 이미지를 최대 긴 변 1600px로 축소
- JPEG quality 88로 압축
- Worker endpoint에 raw image body로 POST
- 최대 30개 결과만 표시
- 결과는 출처, 제목, 링크, 날짜, 썸네일 정보를 저장

결과 표시:

- 종합 리포트 탭: 동일 이미지 발견 여부와 개수
- 동일 이미지 탭: 출처별 카드 목록
- 카드를 누르면 브라우저로 해당 URL 열기

## 3.7 Gemini 요약 리포트

역할:

- 여러 분석값을 사용자가 읽기 쉬운 한국어 문장으로 요약
- 앱이 생성한 conclusion policy와 결합하여 최종 리포트 표시

프롬프트 제한:

- 분석값만 사용
- 2~3문장으로 간결하게 작성
- 직접 촬영 확률 같은 새 숫자 생성 금지
- EXIF 없음이나 ELA만으로 조작 판정 금지
- 결론/진위 판정은 앱 정책이 따로 붙이므로 Gemini는 근거 요약만 작성

fallback:

- Gemini API 키 없음 또는 호출 실패 시 `ReportComposer`가 자체 문장 생성

## 3.8 ELA: Error Level Analysis

역할:

- 원본 이미지를 JPEG로 재압축
- 원본과 재압축 이미지의 차이를 계산
- 차이 지표 score 산출
- heatmap과 overlay 이미지를 생성하여 내부 저장소에 저장

표시 방식:

- 종합 리포트: “참고용 표시”
- 참고 정보 탭:
  - ELA 압축 차이 지표
  - ELA 상세 설명
  - ELA 차이 지도
  - 원본 위 ELA 표시

주의점:

- ELA는 합성 여부를 단독 판정하지 않음
- JPEG가 아닌 이미지에서는 해석 신뢰도가 낮다고 표시
- 낮은 ELA가 “조작 없음”을 의미하지 않음

## 3.9 EXIF 분석

확인 항목:

- 카메라 제조사
- 카메라 모델
- 촬영 시간
- GPS 존재 여부
- 메타데이터 존재 여부

표시 방식:

- 참고 정보 탭에 표시
- Gemini 요약과 conclusion policy의 보조 근거로 사용

주의점:

- EXIF가 없다고 조작이라고 단정하지 않음
- 메신저 전송, 캡처, 편집 앱 저장 과정에서 EXIF가 제거될 수 있음

## 3.10 이미지 품질 TFLite 모델

역할:

- 앱 내부에서 오프라인으로 이미지 품질 상태 분석
- 외부 API 없이 로컬 TensorFlow Lite Interpreter로 실행

분석 절차:

1. 이미지 URI 읽기
2. EXIF orientation 반영
3. 중앙 정사각형 crop
4. 224 x 224 resize
5. RGB 값을 `pixel / 127.5 - 1.0`으로 정규화
6. TFLite 모델 실행
7. 라벨별 threshold와 비교해 결과 출력

라벨:

| 라벨 | 의미 |
|---|---|
| normal | 뚜렷한 품질 제한 없음 |
| blurred | 흔들림/흐림 |
| noisy | 노이즈 |
| low_light | 저조도 |
| overcompressed | 과도한 압축 |
| low_contrast | 저대비 |

표시 방식:

- 종합 리포트 탭: 핵심 상태
- 참고 정보 탭: 라벨별 상세 확률

## 3.11 Room DB 이력 저장

저장 항목:

- 이미지 URI
- AI 생성 점수/상태
- 동일 이미지 발견 여부/개수
- exact match 결과 JSON
- EXIF 정보
- ELA score/status/detail/이미지 URI
- 이미지 품질 라벨/status/detail
- Gemini 또는 fallback 리포트
- 분석 생성 시간

사용 기능:

- 최근 분석 목록 표시
- 결과 재조회
- 개별 삭제
- 전체 삭제
- DB migration

## 3.12 결과 화면 3개 탭

| 탭 | 목적 | 주요 UI |
|---|---|---|
| 종합 리포트 | 사용자가 가장 먼저 보는 요약 화면 | AI 생성 분석, 웹 출처 분석, ELA, 이미지 품질, Gemini 요약 |
| 동일 이미지 | Google Lens Exact Matches 결과 확인 | 출처 카드 목록, 클릭 시 외부 브라우저 이동 |
| 참고 정보 | 보조 분석 상세 확인 | ELA heatmap/overlay, TFLite 품질 상세, EXIF 정보 |

## 3.13 앱의 최종 판단 정책

앱은 “직접 촬영 확률” 또는 “최종 신뢰도”를 만들지 않습니다. 대신 다음과 같은 보수적인 결론 문구를 사용합니다.

| 조건 | 결론 방향 |
|---|---|
| AI 생성 점수 높음 + 동일 이미지 존재 | AI 생성 가능성과 웹 유통 흔적이 모두 있으므로 최초 게시물 확인 필요 |
| AI 생성 점수 높음 | 직접 촬영 원본으로 단정하기 어려움 |
| 동일 이미지 존재 | 재유통/재저장 가능성이 있으므로 최초 게시물 확인 필요 |
| AI 생성 점수 낮음 + EXIF 있음 | 뚜렷한 위험 신호는 없지만 직접 촬영 보증은 아님 |
| 그 외 | 현재 근거만으로 원본 여부 확정 어려움 |

이 정책의 장점:

- 결과를 과장하지 않음
- EXIF/ELA/API 실패 등 불완전한 근거를 단정적으로 해석하지 않음
- 발표 시 “안정성”과 “완성도” 항목에서 설명하기 좋음

---

# 4. PPT 제작 시 추천 배치

## p.1

- 팀원 표
- 역할 분담 표
- 각자 담당 구현 영역 한 줄 요약

## p.2

- 앱 목적
- 사용자 흐름
- 핵심 기능 5개 아이콘/박스
  - AI 생성 분석
  - 동일 이미지 검색
  - EXIF
  - ELA
  - 이미지 품질 모델

## p.3

- 3개 Activity 와이어프레임
- Intent 이동 흐름
- 기본 구현 항목 표

## p.4

- API/ML/리포트 통합 구조
- Cloudflare Worker 구조도
- TFLite 모델 요약

## p.5

- 안정성 체크리스트
- API 실패 대응
- 개인정보/secret 보호
- DB migration
- 결과 해석 안정성

## p.6

- 최종 신뢰도 제거 이유
- 개발하면서 느낀 점
- 향후 개선 방향
- 마무리 문장

