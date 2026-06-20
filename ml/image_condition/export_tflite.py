from __future__ import annotations

import argparse
import tempfile

import tensorflow as tf

from src.constants import LABELS
from src.utils import resolve_project_path, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Export Keras image-condition models to TFLite.")
    parser.add_argument("--model", default="ml/image_condition/outputs/checkpoints/best_model.keras")
    parser.add_argument("--output-dir", default="ml/image_condition/outputs/tflite")
    parser.add_argument("--image-size", type=int, default=224)
    return parser.parse_args()


def convert(saved_model_dir: str, mode: str) -> bytes:
    # TensorFlow 2.16 bundles Keras 3, where direct from_keras_model conversion
    # can fail while tracing. A SavedModel boundary is the stable conversion path.
    converter = tf.lite.TFLiteConverter.from_saved_model(saved_model_dir)
    if mode in {"dynamic", "float16"}:
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
    if mode == "float16":
        converter.target_spec.supported_types = [tf.float16]
    return converter.convert()


def main() -> None:
    args = parse_args()
    model = tf.keras.models.load_model(resolve_project_path(args.model))
    output_dir = resolve_project_path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="image_condition_saved_model_", dir=output_dir) as temp_dir:
        model.export(temp_dir, format="tf_saved_model")
        float_model = convert(temp_dir, mode="float32")
        float16_model = convert(temp_dir, mode="float16")
        dynamic_model = convert(temp_dir, mode="dynamic")
    (output_dir / "image_condition_model_float32.tflite").write_bytes(float_model)
    (output_dir / "image_condition_model_float16.tflite").write_bytes(float16_model)
    (output_dir / "image_condition_model_dynamic.tflite").write_bytes(dynamic_model)
    write_json(
        output_dir / "image_condition_config.json",
        {
            "model_version": 1,
            "labels": list(LABELS),
            "input_width": args.image_size,
            "input_height": args.image_size,
            "input_channels": 3,
            "input_dtype": "float32",
            "input_normalization": "pixel / 127.5 - 1.0",
            "output": "softmax probabilities",
        },
    )
    print(
        f"float32={len(float_model)} bytes, float16={len(float16_model)} bytes, "
        f"dynamic={len(dynamic_model)} bytes"
    )


if __name__ == "__main__":
    main()
