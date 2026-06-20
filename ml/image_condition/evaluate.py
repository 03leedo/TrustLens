from __future__ import annotations

import argparse
import csv
from pathlib import Path

import numpy as np
import tensorflow as tf

from src.constants import LABELS
from src.dataset import build_dataset, read_manifest
from src.metrics import classification_metrics
from src.utils import load_json, resolve_project_path, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Evaluate a trained image-condition model.")
    parser.add_argument("--config", default="ml/image_condition/configs/image_condition_config.json")
    parser.add_argument("--model", default="ml/image_condition/outputs/checkpoints/best_model.keras")
    parser.add_argument("--manifest", help="Override the test manifest.")
    parser.add_argument("--output-dir", help="Override metric output directory.")
    parser.add_argument("--batch-size", type=int)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    config = load_json(resolve_project_path(args.config))
    image_size = int(config["image_size"])
    batch_size = args.batch_size or int(config["training"]["batch_size"])
    manifest_path = resolve_project_path(args.manifest or f"{config['manifest_dir']}/test.csv")
    output_dir = resolve_project_path(args.output_dir or f"{config['output_dir']}/metrics")
    output_dir.mkdir(parents=True, exist_ok=True)

    dataset = build_dataset(manifest_path, image_size, batch_size, False, int(config["seed"]))
    model = tf.keras.models.load_model(resolve_project_path(args.model))
    probabilities = model.predict(dataset, verbose=1)
    rows = read_manifest(manifest_path)
    y_true = np.asarray([int(row["label_index"]) for row in rows], dtype=np.int32)
    metrics, matrix, predictions = classification_metrics(y_true, probabilities, LABELS)
    write_json(output_dir / "eval_metrics.json", metrics)

    with (output_dir / "confusion_matrix.csv").open("w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle)
        writer.writerow(["actual/predicted", *LABELS])
        for label, values in zip(LABELS, matrix):
            writer.writerow([label, *values.tolist()])

    with (output_dir / "predictions_test.csv").open("w", encoding="utf-8", newline="") as handle:
        fieldnames = ["image_path", "actual_label", "predicted_label", "confidence", *LABELS]
        writer = csv.DictWriter(handle, fieldnames=fieldnames)
        writer.writeheader()
        for row, predicted, probability in zip(rows, predictions, probabilities):
            writer.writerow(
                {
                    "image_path": row["image_path"],
                    "actual_label": row["label"],
                    "predicted_label": LABELS[int(predicted)],
                    "confidence": f"{float(np.max(probability)):.8f}",
                    **{label: f"{float(probability[index]):.8f}" for index, label in enumerate(LABELS)},
                }
            )
    print(f"accuracy={metrics['accuracy']:.4f}, macro_f1={metrics['macro_f1']:.4f}")


if __name__ == "__main__":
    main()
