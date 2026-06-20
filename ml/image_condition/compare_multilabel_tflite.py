from __future__ import annotations

import argparse

import numpy as np
import tensorflow as tf

from src.constants import LABELS
from src.multilabel_dataset import iter_preprocessed_images
from src.utils import load_json, resolve_project_path, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Compare v2 Keras and multi-label TFLite outputs.")
    parser.add_argument("--keras-model", default="ml/image_condition/outputs_v2_hdr/checkpoints/best_model.keras")
    parser.add_argument(
        "--tflite-model",
        default="ml/image_condition/outputs_v2_hdr/tflite/image_condition_multilabel_float16.tflite",
    )
    parser.add_argument(
        "--model-config",
        default="ml/image_condition/outputs_v2_hdr/tflite/image_condition_multilabel_config.json",
    )
    parser.add_argument("--manifest", default="ml/image_condition/outputs_v2/manifests/test.csv")
    parser.add_argument("--output", default="ml/image_condition/outputs_v2_hdr/metrics/tflite_compare_float16.json")
    parser.add_argument("--image-size", type=int, default=224)
    parser.add_argument("--limit", type=int, default=300)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    keras_model = tf.keras.models.load_model(resolve_project_path(args.keras_model), compile=False)
    interpreter = tf.lite.Interpreter(model_path=str(resolve_project_path(args.tflite_model)))
    interpreter.allocate_tensors()
    input_detail = interpreter.get_input_details()[0]
    output_detail = interpreter.get_output_details()[0]
    config = load_json(resolve_project_path(args.model_config))
    thresholds = np.asarray([float(config["thresholds"][label]) for label in LABELS], dtype=np.float32)
    differences: list[float] = []
    top1_matches = 0
    decision_matches = 0
    count = 0
    for _, image, _ in iter_preprocessed_images(
        resolve_project_path(args.manifest), args.image_size, args.limit
    ):
        batch = image[np.newaxis, ...].astype(input_detail["dtype"])
        keras_output = keras_model(batch, training=False).numpy()[0]
        interpreter.set_tensor(input_detail["index"], batch)
        interpreter.invoke()
        tflite_output = interpreter.get_tensor(output_detail["index"])[0].astype(np.float32)
        differences.append(float(np.mean(np.abs(keras_output - tflite_output))))
        top1_matches += int(np.argmax(keras_output) == np.argmax(tflite_output))
        decision_matches += int(np.array_equal(keras_output >= thresholds, tflite_output >= thresholds))
        count += 1
    if count == 0:
        raise ValueError("No comparison samples were loaded.")
    payload = {
        "samples": count,
        "top1_agreement": top1_matches / count,
        "threshold_decision_exact_agreement": decision_matches / count,
        "mean_absolute_probability_diff": float(np.mean(differences)),
        "max_sample_mean_absolute_probability_diff": float(np.max(differences)),
    }
    write_json(resolve_project_path(args.output), payload)
    print(payload)


if __name__ == "__main__":
    main()
