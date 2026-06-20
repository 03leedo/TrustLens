# KonIQ-10k Image Condition Classifier

Android 분석 결과의 한계를 설명하기 위한 6-class 보조 분류기다. 진위, 조작, AI 생성 여부를 판정하거나 기존 Hive/ELA 점수를 수정하지 않는다.

## 선택한 접근

- ImageNet 사전학습 `MobileNetV3Small`을 백본으로 사용한다.
- KonIQ-10k의 MOS 상위 30%를 비교적 깨끗한 원본 풀로 사용한다.
- 한 원본에서 6개 클래스를 모두 만들고, 원본 ID를 먼저 train/val/test로 분리한다.
- 1단계에서 백본을 고정하고 분류 헤드를 학습한 뒤, 2단계에서 마지막 30개 계층만 미세조정한다.
- NIMA는 품질 점수 분포 예측 모델이므로 blur/noise/compression 원인 분류를 직접 대체하지 않는다.

라벨 순서는 모델과 Android에서 반드시 동일하게 유지한다.

```text
normal, blurred, noisy, low_light, overcompressed, low_contrast
```

## 데이터 확인

현재 데이터는 다음처럼 자동 탐색된다. 폴더명이 `KonIQ-10k`와 정확히 같을 필요는 없다.

```text
ml/datasets/raw/**/koniq10k_scores_and_distributions.csv
ml/datasets/raw/**/512x384/*.jpg
```

메타데이터에 없는 이미지는 학습에서 제외하고 `dataset_report.json`에 개수를 기록한다. 현재 로컬 데이터는 이미지 10,373장 중 공식 점수 CSV와 일치하는 10,073장을 사용 가능하다.

## 실행

가상환경은 프로젝트의 `.venv_ml`을 기준으로 한다.

```powershell
.\.venv_ml\Scripts\python.exe ml\image_condition\prepare_koniq_condition.py --dry-run
.\.venv_ml\Scripts\python.exe ml\image_condition\prepare_koniq_condition.py
.\.venv_ml\Scripts\python.exe ml\image_condition\train.py
.\.venv_ml\Scripts\python.exe ml\image_condition\evaluate.py
.\.venv_ml\Scripts\python.exe ml\image_condition\export_tflite.py
.\.venv_ml\Scripts\python.exe ml\image_condition\compare_tflite.py
```

외부 이미지 예측:

```powershell
.\.venv_ml\Scripts\python.exe ml\image_condition\predict.py "C:\path\to\image.jpg"
```

이미 생성된 processed 폴더를 의도적으로 교체할 때만 `--overwrite`를 사용한다.

## 빠른 검증

전체 학습 전에 작은 별도 데이터로 파이프라인을 확인할 수 있다.

```powershell
.\.venv_ml\Scripts\python.exe ml\image_condition\prepare_koniq_condition.py `
  --num-originals 24 `
  --output-root ml/datasets/processed/image_condition_smoke `
  --manifest-dir ml/image_condition/outputs/smoke/manifests

.\.venv_ml\Scripts\python.exe ml\image_condition\train.py `
  --manifest-dir ml/image_condition/outputs/smoke/manifests `
  --output-dir ml/image_condition/outputs/smoke/checkpoints `
  --head-epochs 1 `
  --fine-tune-epochs 0 `
  --batch-size 8
```

스모크 학습의 정확도는 모델 품질을 뜻하지 않는다. 코드와 텐서 형태, 저장 경로가 정상인지 확인하는 용도다.

## 실제 배포 전 필수 검증

합성 test 성능만으로 배포하지 않는다. 스마트폰 촬영, 메신저 저장, 스크린샷 등 실제 이미지로 구성한 외부 테스트셋을 별도로 만들어야 한다. 앱에서는 검증셋으로 정한 confidence/margin 기준 아래에서 단정 대신 `복합 또는 불확실한 상태`를 표시한다.

현재 본 학습 결과는 [RESULTS.md](RESULTS.md)에 기록했다. 합성 hold-out test는 accuracy 0.9089, macro-F1 0.9096이며, Android TFLite 후보는 1.91MB float16 모델이다.

## v2: LOL-v2 + RealBlur multi-label 학습

실제 저조도와 카메라 흔들림, 두 열화의 동시 발생을 다루는 v2 파이프라인을 추가했다. SPAQ와 SIDD는 사용하지 않는다.

원본 데이터 위치:

```text
ml/datasets/raw/LOL-v2/
ml/datasets/raw/RealBlur-J_ECC_IMCORR_centroid_itensity_ref/
```

v2는 각 열화를 독립 sigmoid로 출력한다. 실사 데이터에서 데이터셋이 보증하지 않는 라벨은 음성으로 간주하지 않고 `-1`로 두어 masked binary cross-entropy에서 제외한다. LOL-v2 저조도에 카메라 흔들림을 합성한 복합 샘플과, 밝은 광원은 남기고 주변을 어둡게 만든 혼합 노출 저조도 샘플도 포함한다.

```powershell
.\.venv_ml\Scripts\python.exe ml\image_condition\prepare_mixed_condition.py
.\.venv_ml\Scripts\python.exe ml\image_condition\train_multilabel.py
.\.venv_ml\Scripts\python.exe ml\image_condition\evaluate_multilabel.py
.\.venv_ml\Scripts\python.exe ml\image_condition\export_multilabel_tflite.py
.\.venv_ml\Scripts\python.exe ml\image_condition\compare_multilabel_tflite.py
```

이미 전처리된 실사 이미지를 유지하면서 manifest와 추가 합성 샘플만 재생성하려면 다음을 사용한다.

```powershell
.\.venv_ml\Scripts\python.exe ml\image_condition\prepare_mixed_condition.py --reuse-prepared
```

현재 최종 후보는 `outputs_v2_hdr`에 있다. 임계값은 validation split에서 클래스별 F1이 최대가 되도록 보정했으며 test나 외부 실사진으로 조정하지 않았다.
