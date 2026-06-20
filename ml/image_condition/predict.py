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
from src.utils import resolve_project_path, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Run the image-condition TFLite model on arbitrary images.")
    parser.add_argument("images", nargs="+", help="Image files to classify.")
    parser.add_argument(
        "--model",
        default="ml/image_condition/outputs/tflite/image_condition_model_float16.tflite",
    )
    parser.add_argument("--image-size", type=int, default=224)
    parser.add_argument("--output", help="Optional JSON output path.")
    return parser.parse_args()


def quantize_input(array: np.ndarray, detail: dict[str, object]) -> np.ndarray:
    dtype = detail["dtype"]
    if np.issubdtype(dtype, np.floating):
        return array.astype(dtype)
    scale, zero_point = detail["quantization"]
    if scale == 0:
        raise ValueError("Integer TFLite input has an invalid quantization scale.")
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
            prepared = center_crop_resize(image, args.image_size)
        array = np.asarray(prepared, dtype=np.float32) / 127.5 - 1.0
        batch = quantize_input(array[np.newaxis, ...], input_detail)
        interpreter.set_tensor(input_detail["index"], batch)
        interpreter.invoke()
        probabilities = dequantize_output(interpreter.get_tensor(output_detail["index"]), output_detail)[0]
        ranking = np.argsort(probabilities)[::-1]
        results.append(
            {
                "path": str(path),
                "file_name": path.name,
                "file_size_bytes": path.stat().st_size,
                "width": width,
                "height": height,
                **stats,
                "top_label": LABELS[int(ranking[0])],
                "confidence": float(probabilities[ranking[0]]),
                "second_label": LABELS[int(ranking[1])],
                "second_confidence": float(probabilities[ranking[1]]),
                "top1_top2_margin": float(probabilities[ranking[0]] - probabilities[ranking[1]]),
                "probabilities": {
                    label: float(probabilities[index]) for index, label in enumerate(LABELS)
                },
            }
        )

    if args.output:
        write_json(resolve_project_path(args.output), results)
    print(json.dumps(results, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
