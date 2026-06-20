# Manipulation Localization Model

This pipeline trains a lightweight RGB model that produces two outputs:

- image-level conventional manipulation probability
- pixel-level manipulation mask for a heatmap/overlay

It uses CASIA2 `Au`, `Tp`, and `CASIA 2 Groundtruth`, plus CoMoFoD Small v2
`*_O*`, `*_F*`, and `*_B.png` files. All variants sharing a CoMoFoD numeric ID
stay in the same train/validation/test split.

```powershell
powershell -ExecutionPolicy Bypass -File .\ml\manipulation_localization\train_localizer.ps1 -Step prepare -MaxPerSourceLabel 1000
powershell -ExecutionPolicy Bypass -File .\ml\manipulation_localization\train_localizer.ps1 -Step train -RunName manipulation-v1
powershell -ExecutionPolicy Bypass -File .\ml\manipulation_localization\train_localizer.ps1 -Step export
```

Run the full dataset by omitting `-MaxPerSourceLabel`. Prepared data and runs
remain ignored by Git. The export step writes:

- `app/src/main/assets/manipulation_localizer.tflite`
- `app/src/main/assets/manipulation_localizer_config.json`

Model interface:

```text
input:       [1, 192, 192, 3] float32 RGB normalized to [-1, 1]
image head:  [1, 1] float32 sigmoid
mask head:   [1, 192, 192, 1] float32 sigmoid
```

The output is supporting forensic evidence, not proof of manipulation. A low
score means that this model did not find a learned manipulation pattern.
