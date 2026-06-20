from __future__ import annotations

import argparse
import json
from pathlib import Path

import cv2
import numpy as np
import tensorflow as tf
from PIL import Image, ImageOps

from src.constants import LABELS
from src.transforms import center_crop_resize
from src.utils import load_json, resolve_project_path, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Run the v2 multi-label TFLite model on images.")
    parser.add_argument("images", nargs="+")
    parser.add_argument(
        "--model",
        default="ml/image_condition/outputs_v2/tflite/image_condition_multilabel_float16.tflite",
    )
    parser.add_argument(
        "--model-config",
        default="ml/image_condition/outputs_v2/tflite/image_condition_multilabel_config.json",
    )
    parser.add_argument("--output")
    return parser.parse_args()


def quantize_input(array: np.ndarray, detail: dict[str, object]) -> np.ndarray:
    dtype = detail["dtype"]
    if np.issubdtype(dtype, np.floating):
        return array.astype(dtype)
    scale, zero_point = detail["quantization"]
    limits = np.iinfo(dtype)
    return np.clip(np.round(array / scale + zero_point), limits.min, limits.max).astype(dtype)


def dequantize_output(array: np.ndarray, detail: dict[str, object]) -> np.ndarray:
    if np.issubdtype(array.dtype, np.floating):
        return array.astype(np.float32)
    scale, zero_point = detail["quantization"]
    return (array.astype(np.float32) - zero_point) * scale


def image_stats(image: Image.Image) -> dict[str, float]:
    rgb = np.asarray(image.convert("RGB"), dtype=np.uint8)
    gray = cv2.cvtColor(rgb, cv2.COLOR_RGB2GRAY)
    return {
        "brightness_mean": float(np.mean(gray) / 255.0),
        "contrast_std": float(np.std(gray) / 255.0),
        "laplacian_variance": float(cv2.Laplacian(gray, cv2.CV_64F).var()),
    }


def main() -> None:
    args = parse_args()
    model_config = load_json(resolve_project_path(args.model_config))
    labels = tuple(model_config.get("labels", LABELS))
    thresholds = {label: float(model_config["thresholds"][label]) for label in labels}
    image_size = int(model_config["input_width"])
    interpreter = tf.lite.Interpreter(model_path=str(resolve_project_path(args.model)))
    interpreter.allocate_tensors()
    input_detail = interpreter.get_input_details()[0]
    output_detail = interpreter.get_output_details()[0]
    results: list[dict[str, object]] = []

    for value in args.images:
        path = Path(value).expanduser().resolve()
        with Image.open(path) as opened:
            image = ImageOps.exif_transpose(opened).convert("RGB")
            width, height = image.size
            stats = image_stats(image)
            prepared = center_crop_resize(image, image_size)
        array = np.asarray(prepared, dtype=np.float32) / 127.5 - 1.0
        batch = quantize_input(array[np.newaxis, ...], input_detail)
        interpreter.set_tensor(input_detail["index"], batch)
        interpreter.invoke()
        probabilities = dequantize_output(interpreter.get_tensor(output_detail["index"]), output_detail)[0]
        probability_map = {label: float(probabilities[index]) for index, label in enumerate(labels)}
        degradation_labels = [
            label
            for label in labels
            if label != "normal" and probability_map[label] >= thresholds[label]
        ]
        if degradation_labels:
            detected = sorted(degradation_labels, key=lambda label: probability_map[label], reverse=True)
            decision = "degraded"
        elif probability_map.get("normal", 0.0) >= thresholds.get("normal", 0.5):
            detected = ["normal"]
            decision = "normal"
        else:
            detected = []
            decision = "uncertain"
        ranking = np.argsort(probabilities)[::-1]
        results.append(
            {
                "path": str(path),
                "file_name": path.name,
                "file_size_bytes": path.stat().st_size,
                "width": width,
                "height": height,
                **stats,
                "decision": decision,
                "detected_labels": detected,
                "top_label": labels[int(ranking[0])],
                "confidence": float(probabilities[ranking[0]]),
                "thresholds": thresholds,
                "probabilities": probability_map,
            }
        )

    if args.output:
        write_json(resolve_project_path(args.output), results)
    print(json.dumps(results, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
