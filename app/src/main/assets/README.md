Place the trained TensorFlow Lite model at `app/src/main/assets/model.tflite`.

The app expects a MobileNetV2-style binary classifier with a single float output:

- `0.0`: likely real
- `1.0`: likely AI-generated or manipulated

You can generate and copy this file with:

```powershell
python ml\train_cifake_mobilenetv2.py --data-dir ml\datasets\cifake --copy-to-android
```
