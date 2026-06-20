# KonIQ-10k Image Condition Classifier 수정 학습계획서

## 결론

1차 모델은 **ImageNet 사전학습 MobileNetV3Small + 자체 6-class 분류 헤드**로 진행한다. 이는 완전한 처음부터의 학습도, 목적이 다른 NIMA 모델을 그대로 붙이는 것도 아닌 전이학습 방식이다. CPU 환경에서도 먼저 헤드만 빠르게 학습할 수 있고 TFLite 배포 경로가 단순하다.

NIMA 계열은 이미지에 대한 1~10점 평가 분포나 평균 품질/미학 점수를 예측하는 데 맞춰져 있다. 현재 앱이 필요한 `blurred`, `noisy`, `low_light`, `overcompressed`, `low_contrast`의 원인 라벨을 직접 주지 않으므로 주 모델로 채택하지 않는다. 추후 “전체 품질 점수”가 필요할 때 비교 기준으로만 검토한다.

근거 자료: [NIMA 원 논문](https://arxiv.org/abs/1709.05424), [MobileNetV3 원 논문](https://arxiv.org/abs/1905.02244), [TensorFlow MobileNetV3Small API](https://www.tensorflow.org/api_docs/python/tf/keras/applications/MobileNetV3Small)

## 원 계획에서 수정한 핵심 사항

### 1. 샘플 수 정의

`각 클래스당 1,500개`는 **총 원본 1,500개를 선택하고, 각 원본에서 6개 상태를 하나씩 생성해 총 9,000개**로 정의한다. 클래스별로 다른 원본을 고르면 내용 자체가 라벨 단서가 될 수 있다.

### 2. Normal 라벨 정제

KonIQ-10k 원본 전체를 Normal로 보지 않는다. 점수 CSV와 이미지가 일치하는 10,073장 중 MOS 상위 30%이면서 KonIQ `quality_factor >= 95`인 이미지를 원본 후보로 사용한다. 현재 로컬 폴더의 추가 이미지 300장은 점수 메타데이터가 없어 제외한다. Normal 샘플 일부에는 quality 80~100의 가벼운 JPEG 저장을 적용해 일반적인 JPEG 자체를 과압축으로 오인하지 않게 한다.

MOS가 높아도 모든 열화가 없다고 보장되지는 않는다. 따라서 외부 실사진 검증에서 Normal 오탐을 반드시 따로 확인한다.

### 3. 데이터 누수 방지

원본 ID를 seed 42로 먼저 70/15/15로 나눈 뒤 각 split 내부에서 6개 샘플을 만든다. `dataset_report.json`에 split 간 원본 ID 교집합이 비어 있는지 기록한다.

### 4. 합성기 지문 완화

- 고정된 3~4개 강도 대신 연속 범위에서 강도를 뽑는다.
- 모든 클래스 결과를 동일한 JPEG quality 95로 최종 저장한다.
- Overcompressed만 그 전에 낮은 품질 JPEG round-trip을 거친다.
- Low Contrast는 평균 밝기를 크게 바꾸지 않는 대비 조정을 사용한다.
- Low Light에는 일부 샘플에만 약한 센서형 노이즈를 섞는다.

합성 test는 같은 생성 알고리즘을 공유하므로 실제 일반화 성능을 과대평가할 수 있다. 최종 성공 기준에는 외부 실사진 테스트를 포함한다.

### 5. 학습 방식

입력은 224x224 RGB, 범위는 `[-1, 1]`이다. Keras `MobileNetV3Small(include_preprocessing=False)`를 명시하여 이 범위와 맞춘다. 기본 학습은 다음 두 단계다.

1. 백본 고정, Adam 1e-3, 최대 8 epoch
2. 마지막 30개 계층만 해제하되 BatchNorm은 고정, Adam 5e-5, 최대 12 epoch

손실은 클래스 인덱스를 직접 쓰는 Sparse Categorical Cross Entropy다. 체크포인트와 조기 종료는 accuracy보다 안정적인 `val_loss`를 기준으로 한다.

### 6. 약한 augmentation만 허용

수평 뒤집기와 약 3.5% resize-crop만 사용한다. augmentation은 TFLite 그래프에 랜덤 연산이 남지 않도록 모델 내부가 아닌 `tf.data` 입력 파이프라인에서 수행한다. blur, noise, brightness, contrast, JPEG 변형은 라벨 의미를 바꿀 수 있어 학습 augmentation에서 제외한다.

### 7. 평가 기준 분리

합성 test 1차 목표:

```text
accuracy >= 0.85
macro_f1 >= 0.80
```

배포 전 외부 실사진 목표:

```text
클래스별 최소 50장 이상
macro_f1 >= 0.70 (초기 목표)
Normal false-warning rate 별도 보고
카카오톡/메신저, 스크린샷, 실제 저조도/흔들림 포함
```

실사진 데이터에는 복합 열화가 존재하므로 `단일 정답 없음/복합 상태` 평가 묶음도 별도로 둔다.

### 8. Confidence 정책

0.55/0.75 같은 임의 고정값을 바로 앱 정책으로 쓰지 않는다. validation 예측에서 confidence와 top-1/top-2 margin을 분석해 임계값을 정한다. 임계값 아래에서는 `복합 또는 불확실한 상태`로 abstain한다.

### 9. Quantization

float32, float16, dynamic-range TFLite를 모두 만들고 같은 test manifest에서 비교한다.

```text
Top-1 일치율 >= 98%
평균 확률 절대 차이 <= 0.03
macro_f1 감소 <= 0.02
```

이 조건과 실제 Android 지연시간/파일 크기를 함께 보고 배포 모델을 고른다. full-int8은 대표 데이터셋과 Android 입력 양자화 처리가 추가로 필요하므로 2차 최적화로 미룬다.

## 단계별 실행

### Phase A — 파이프라인 검증

24개 원본, 총 144개 합성 샘플로 prepare와 1 epoch 학습을 실행한다. 이 결과는 품질 평가에 사용하지 않는다.

### Phase B — 1차 학습

1,500개 원본에서 9,000개 샘플을 만들고 두 단계 전이학습을 수행한다. CPU만 사용하면 시간이 오래 걸리므로 먼저 head-only 결과를 확인한 후 fine-tuning을 진행한다.

### Phase C — 오류 분석

confusion matrix에서 Low Light/Noisy, Blurred/Low Contrast, Overcompressed/Noisy 혼동을 확인한다. 단순 accuracy가 높더라도 특정 클래스 recall이 낮으면 배포하지 않는다.

### Phase D — 외부 실사진 검증

학습에 쓰지 않은 스마트폰·메신저·스크린샷 표본으로 재평가한다. 합성 test와 차이가 크면 생성 강도 조정보다 먼저 실제 라벨 데이터를 소량 추가해 미세조정한다.

### Phase E — TFLite 및 Android

Keras/TFLite 동등성 검증 후 모델, 라벨 순서, 정규화 규칙을 config asset으로 함께 배포한다. 이 분류 결과는 Hive/ELA/최종 신뢰도 수치를 수정하지 않고 해석 주의 문구에만 사용한다.

## 완료 기준

- 데이터 integrity 및 split 누수 보고서 생성
- 합성 test 지표와 클래스별 confusion matrix 저장
- 외부 실사진 결과 별도 저장
- TFLite 동등성 기준 통과
- Android 입력 정규화와 라벨 순서 일치
- condition 결과가 Hive/ELA/최종 신뢰도 점수를 변경하지 않음

## 2026-06-19 실행 결과

원본 1,500장, 합성 샘플 9,000장으로 8+12 epoch 학습을 완료했다. 합성 hold-out test accuracy는 0.9089, macro-F1은 0.9096이다. float16 TFLite는 1.91MB이며 Keras Top-1과 99.67% 일치했다. 자세한 클래스별 결과는 `RESULTS.md`에 기록했다.

학습·변환 파이프라인은 완료됐지만, 외부 실사진 검증과 Android UI 연결은 별도 완료 조건으로 남아 있다. 합성 test 성능만으로 앱에 즉시 배포하지 않는다.

## Condition과 처리 이력의 분리

2026-06-19 첫 실사진 점검에서 직접 촬영본, 카카오톡 전송본, 화면 캡처본 모두 시각적 상태는 Normal로 분류됐다. 카카오톡 전송본은 quality 약 90으로 재인코딩되고 긴 변이 1,000px로 축소됐지만, 이는 강한 JPEG 아티팩트를 의미하지 않는다. 따라서 `Overcompressed`를 `메신저를 거친 이미지`와 동일시하면 안 된다.

Android에서는 다음 두 결과를 분리한다.

```text
Image Condition ML
  visible blur / noise / low light / strong compression / low contrast

Input Processing Guard
  JPEG 여부 / PNG 스크린샷 가능성 / EXIF 제거 / 공유·재저장 가능성
```

특히 PNG·WebP·스크린샷 또는 공유 앱이 재인코딩한 JPEG에서는 condition이 Normal이어도 ELA 제한 문구를 표시한다. 이 가드는 품질 분류 확률이나 Hive 점수를 변경하지 않고 분석 가능 범위만 설명한다.
