# CIFAKE MobileNetV2 Training

데이터셋만 넣으면 MobileNetV2 전이학습, 평가, TFLite 변환까지 실행되는 학습 파이프라인입니다.

## 데이터셋 구조

권장 구조:

```text
ml/datasets/cifake/
  train/
    REAL/
    FAKE/
  test/
    REAL/
    FAKE/
```

`validation` 또는 `val` 폴더가 없으면 `train` 폴더에서 기본 20%를 검증셋으로 나눕니다.

직접 폴더만 둬도 됩니다:

```text
ml/datasets/cifake/
  REAL/
  FAKE/
```

이 경우에도 자동으로 train/validation split을 만듭니다.

## 설치

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r ml\requirements.txt
```

## 실행

```powershell
python ml\train_cifake_mobilenetv2.py --data-dir ml\datasets\cifake --copy-to-android
```

또는:

```powershell
.\ml\train_cifake.ps1 -DataDir ml\datasets\cifake -Epochs 10 -FineTuneEpochs 5 -CopyToAndroid
```

학습 결과는 `ml/runs/<run-name>/`에 저장됩니다.

## 주요 산출물

- `model.keras`: 최종 Keras 모델
- `best.keras`: 검증 AUC 기준 best checkpoint
- `model_float32.tflite`: Android 기본 복사용 TFLite
- `model_float16.tflite`: 용량을 줄인 TFLite
- `labels.txt`: `REAL`, `FAKE` 순서
- `metadata.json`: 입력/출력 계약과 평가 지표
- `training_history.csv`: epoch별 학습 로그

`--copy-to-android`를 붙이면 `app/src/main/assets/model.tflite`로 자동 복사됩니다.

## Android 입력 계약

이 모델은 앱의 `TfLiteAiClassifier`와 맞춰져 있습니다.

- 입력: `224x224x3` float32
- 정규화: MobileNetV2 방식 `[-1, 1]`
- 출력: sigmoid 1개
- 출력 의미: `FAKE` 확률

## 오프라인 실행

처음 실행 시 `--weights imagenet` 기본값은 MobileNetV2 사전학습 가중치를 내려받을 수 있습니다.
네트워크가 없으면 아래처럼 처음부터 학습하세요.

```powershell
python ml\train_cifake_mobilenetv2.py --data-dir ml\datasets\cifake --weights none --copy-to-android
```
