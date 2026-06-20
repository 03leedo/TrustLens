AI-generated image detection uses Hive's API. Exact web matches use SerpApi's
Google Lens Exact Matches API when a public image URL is available. ELA is a
reference visualization only and is not treated as an authenticity verdict.

The bundled image-quality model is:

- `app/src/main/assets/image_condition_multilabel.tflite`
- `app/src/main/assets/image_condition_multilabel_config.json`

It reports visible `blurred`, `noisy`, `low_light`, `overcompressed`, and
`low_contrast` limitations independently. `normal` is shown only when no
degradation label crosses its validation-calibrated threshold.
