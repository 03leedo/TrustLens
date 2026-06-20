# 학습 결과

## 본 학습

실행 조건:

```text
원본: 1,500장 (KonIQ MOS 상위 30%, quality_factor >= 95)
합성 샘플: 9,000장
split 원본 수: train 1,050 / val 225 / test 225
모델: ImageNet pretrained MobileNetV3Small
학습: frozen head 8 epoch + 마지막 30계층 fine-tuning 12 epoch
seed: 42
```

합성 hold-out test 결과:

| Class | Precision | Recall | F1 |
|---|---:|---:|---:|
| Normal | 0.8541 | 0.8844 | 0.8690 |
| Blurred | 1.0000 | 0.9778 | 0.9888 |
| Noisy | 0.9867 | 0.9911 | 0.9889 |
| Low Light | 0.9086 | 0.7956 | 0.8483 |
| Overcompressed | 0.9585 | 0.9244 | 0.9412 |
| Low Contrast | 0.7704 | 0.8800 | 0.8216 |

```text
accuracy: 0.9089
macro_f1: 0.9096
weighted_f1: 0.9096
```

가장 큰 혼동은 Low Light 225장 중 44장이 Low Contrast로 분류된 경우다. 실제 이미지에서 이 두 상태가 함께 나타날 수 있으므로 앱에서는 top-2 차이가 작을 때 복합 상태 문구를 사용해야 한다.

이 결과는 같은 합성 생성 규칙을 공유하는 hold-out test 결과다. 실제 스마트폰·메신저·스크린샷 성능으로 간주하면 안 되며 외부 실사진 검증이 다음 필수 단계다.

## TFLite

| 모델 | 크기 | Keras Top-1 일치 | 평균 확률 절대 차이 | 결정 |
|---|---:|---:|---:|---|
| float32 | 3,746,780 bytes | 기준 모델 | 기준 모델 | 보관 |
| float16 | 1,910,336 bytes | 99.67% | 0.00136 | Android 후보 |
| dynamic | 1,113,472 bytes | 95.00% | 0.02100 | 탈락 |

동등성 비교는 test manifest 앞 300장으로 수행했다. 현재 배포 후보는 float16이다.

## 산출물

```text
ml/image_condition/outputs/checkpoints/best_model.keras
ml/image_condition/outputs/metrics/eval_metrics.json
ml/image_condition/outputs/metrics/confusion_matrix.csv
ml/image_condition/outputs/metrics/predictions_test.csv
ml/image_condition/outputs/tflite/image_condition_model_float16.tflite
ml/image_condition/outputs/tflite/image_condition_config.json
ml/image_condition/outputs/metrics/tflite_compare_float16.json
```

## 첫 외부 실사진 점검 — 2026-06-19

사용자가 직접 촬영한 3장, 각 사진의 카카오톡 전송본 3장, 전송본을 화면 캡처한 PNG 3장을 float16 TFLite로 평가했다.

| 묶음 | 원본 촬영 | 카카오톡 전송본 | 화면 캡처 |
|---|---:|---:|---:|
| 에어컨 | Normal 0.784 | Normal 0.652 | Normal 0.614 |
| 침대 | Normal 0.865 | Normal 0.853 | Normal 0.865 |
| 사람 | Normal 0.992 | Normal 0.991 | Normal 0.982 |

카카오톡 전송본은 모두 원본의 4,000px 또는 3,000px 긴 변을 1,000px로 줄였고, 파일 크기는 약 2.5~3.1MB에서 119~179KB로 감소했다. EXIF 항목 수도 12개에서 1개로 감소했다. 그러나 JPEG 양자화표는 대략 quality 90 수준으로, 학습 시 Normal에 포함한 일반 JPEG quality 80~100 범위에 해당한다. 따라서 `시각적 화질 상태=Normal`은 현재 클래스 정의와 일치한다.

이 점검으로 다음 경계를 확인했다.

- Condition 모델은 화면에 보이는 blur/noise/light/contrast/강한 압축을 분류한다.
- Condition 모델은 카카오톡 전송, 재저장, 스크린샷 같은 처리 이력을 판별하지 않는다.
- 카카오톡 전송본은 Normal이어도 리사이즈·재인코딩됐으므로 ELA 해석에는 별도 주의가 필요하다.
- PNG 스크린샷은 Normal이어도 원본 JPEG 압축 이력을 보존하지 않으므로 ELA를 원본 진위 근거처럼 사용하면 안 된다.

따라서 Android에는 ML과 별도로 `입력 형식/처리 이력 가드`가 필요하다. 파일명, MIME, EXIF 유무, 해상도 패턴을 이용해 `공유·재저장 가능성`과 `스크린샷/비-JPEG로 인한 ELA 제한`을 표시하되 Hive 점수나 최종 신뢰도를 직접 변경하지 않는다.

원시 예측 결과는 `ml/image_condition/outputs/real_examples_20260619.json`에 저장했다.

## 두 번째 외부 실사진 점검 — 흔들림/저조도 스트레스 테스트

서로 다른 원본 장면 4개를 원본 촬영본, 카카오톡 전송본, 화면 캡처본으로 나눈 12장에 대해 float16 TFLite 모델을 평가했다.

| 조건 | 원본 촬영 | 카카오톡 전송본 | 화면 캡처 | 판정 |
|---|---:|---:|---:|---|
| 흔들림 A | Blurred 0.849 | Blurred 0.824 | Blurred 0.746 | 성공 |
| 흔들림 B | Low Contrast 0.717 | Low Contrast 0.695 | Low Contrast 0.582 | Blur 미검출 |
| 저조도 | Normal 0.939 | Normal 0.925 | Normal 0.936 | Low Light 미검출 |
| 저조도 + 흔들림 | Blurred 1.000 | Blurred 1.000 | Blurred 1.000 | 흔들림만 검출 |

동일 장면의 원본/카카오톡/화면 캡처는 세 묶음 모두 같은 top-1을 유지했다. 따라서 이번 결과에서 전달 방식보다 장면 특성이 분류에 더 큰 영향을 주었다.

float32 TFLite와도 비교했으며 12장 모두 top-1이 일치했다. float16과 float32의 top-1 confidence 절대 차이는 평균 0.00941, 최대 0.02717이었다. 이번 실패는 float16 양자화 때문이 아니다.

실패 원인은 학습 문제 정의와 합성 데이터에서 찾을 수 있다.

- 학습의 Low Light는 깨끗한 이미지 전체에 gamma와 밝기 계수를 적용한 균일한 암부다. 실제 저조도 사진처럼 어두운 실내와 과노출 모니터가 동시에 있는 큰 동적 범위를 충분히 표현하지 못한다.
- 현재 softmax 단일 라벨 모델은 `저조도 + 흔들림` 같은 복합 열화를 동시에 출력할 수 없다. 강한 흔들림이 있으면 Low Light 확률이 거의 0으로 눌린다.
- 실제 카메라 흔들림의 방향·길이·회전 궤적이 현재 수평/대각선 직선 커널과 다른 경우 Low Contrast로 오인할 수 있다.

이 4개 원본 장면만으로 일반 성능을 추정할 수는 없지만, 현재 모델을 그대로 배포 가능한 상태로 판단하기에는 명확한 실패 사례다. 다음 학습에서는 실제 저조도/흔들림 샘플, 복합 열화 조합, 더 다양한 모션 커널을 추가하고 multi-label sigmoid 출력 또는 별도 품질 헤드 구성을 검토해야 한다.

원시 예측 결과는 다음 파일에 저장했다.

```text
ml/image_condition/outputs/real_stress_20260619.json
ml/image_condition/outputs/real_stress_20260619_float32.json
```

## v2 실사 혼합 multi-label 학습 — 2026-06-19

### 데이터와 학습

기존 KonIQ 합성 데이터에 LOL-v2 Real Captured와 RealBlur-J를 추가했다. SPAQ와 SIDD는 사용하지 않았다.

```text
LOL-v2: Train 689쌍, 공식 Test 100쌍
RealBlur-J: 234개 장면, 4,913 blur/GT 쌍
최종 sample 수: train 17,146 / val 3,477 / test 3,570
RealBlur split: 장면 단위 164 / 35 / 35
LOL-v2 split: 기존 Train의 620 / 69, 공식 Test 100
source-group split overlap: 0
손상/누락 파일: 0
```

출력은 6-class softmax에서 독립 sigmoid multi-label로 변경했다. 실사 데이터가 보증하지 않는 라벨은 `unknown=-1`로 마스킹했다. 저조도+흔들림 복합 샘플과, 화면·램프 같은 밝은 영역은 보존하면서 주변 노출만 낮춘 혼합 노출 저조도 샘플을 자동 생성했다. 사용자 외부 검증 사진은 학습과 threshold 보정에 사용하지 않았다.

기존 v1 가중치에서 시작해 첫 실사 혼합 v2를 학습한 뒤, 혼합 노출 샘플 2,100장을 추가하여 v2 HDR 후보를 2 epoch frozen head + 4 epoch fine-tuning으로 학습했다.

### 혼합 test 결과

threshold는 validation split에서 label별 F1 최대값으로 정했다.

| Label | Threshold | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| Normal | 0.70 | 0.6787 | 0.5785 | 0.6246 |
| Blurred | 0.10 | 0.9648 | 0.8109 | 0.8812 |
| Noisy | 0.84 | 0.9861 | 0.9467 | 0.9660 |
| Low Light | 0.26 | 0.8956 | 0.9314 | 0.9132 |
| Overcompressed | 0.39 | 0.9127 | 0.9289 | 0.9207 |
| Low Contrast | 0.40 | 0.6655 | 0.8222 | 0.7356 |

```text
known-label accuracy: 0.9383
macro-F1: 0.8402
fully-known exact match: 0.7744
```

macro-F1은 v1의 같은 합성 hold-out 수치와 직접 비교할 수 없다. v2 test에는 별도 촬영 장면의 RealBlur와 LOL-v2 공식 Test가 포함되고 일부 라벨은 unknown으로 평가에서 제외되기 때문이다.

### 외부 12장 재검증

| 조건 | 원본 촬영 | 카카오톡 전송본 | 화면 캡처 | 판정 |
|---|---:|---:|---:|---|
| 흔들림 A | Blurred 0.992 | Blurred 0.990 | Blurred 0.983 | 성공 |
| 흔들림 B | Blurred 0.330 | Blurred 0.286 | Blurred 0.433 | 성공 |
| 저조도 단독 | Normal 0.839 | Normal 0.833 | Normal 0.861 | 촬영 환경 저조도는 미검출 |
| 저조도 + 흔들림 | Blur 1.000 + Low Light 0.491 | Blur 1.000 + Low Light 0.460 | Blur 1.000 + Low Light 0.452 | 복합 검출 성공 |

저조도 단독 사진은 촬영 환경은 어두웠지만 휴대폰 후처리와 밝은 모니터 때문에 모델 입력 중앙 crop의 평균 밝기가 0.266이었다. LOL-v2 Low의 중앙값 0.047과 크게 다르고 LOL-v2 Normal의 관측 범위 0.233~0.550에 들어간다. 따라서 현재 condition 모델은 촬영 당시 조도나 카메라 ISO를 추정하는 모델이 아니라 최종 파일에 보이는 저조도 열화를 감지한다. 촬영 환경 저조도까지 표시하려면 EXIF ISO/노출시간 또는 별도 장면 조도 신호를 사용해야 한다.

### TFLite

```text
float32: 3,749,656 bytes
float16: 1,913,212 bytes
dynamic: 1,116,304 bytes
```

float16 후보를 test 300장으로 비교한 결과:

```text
Keras top-1 agreement: 99.67%
threshold decision exact agreement: 99.00%
mean absolute probability difference: 0.001405
```

최종 후보 산출물:

```text
ml/image_condition/outputs_v2_hdr/checkpoints/best_model.keras
ml/image_condition/outputs_v2_hdr/metrics/eval_metrics.json
ml/image_condition/outputs_v2_hdr/metrics/thresholds.json
ml/image_condition/outputs_v2_hdr/tflite/image_condition_multilabel_float16.tflite
ml/image_condition/outputs_v2_hdr/tflite/image_condition_multilabel_config.json
ml/image_condition/outputs_v2_hdr/real_stress_20260619.json
```
