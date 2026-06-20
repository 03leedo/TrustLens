from __future__ import annotations

import argparse
import csv
from pathlib import Path
from typing import Any

import numpy as np
import tensorflow as tf
from sklearn.metrics import f1_score, precision_score, recall_score

from src.constants import LABELS
from src.dataset import read_manifest
from src.multilabel_dataset import TARGET_FIELDS, build_multilabel_dataset
from src.utils import load_json, resolve_project_path, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Calibrate and evaluate the v2 multi-label condition model.")
    parser.add_argument("--config", default="ml/image_condition/configs/image_condition_v2_config.json")
    parser.add_argument("--model", default="ml/image_condition/outputs_v2/checkpoints/best_model.keras")
    parser.add_argument("--manifest-dir")
    parser.add_argument("--output-dir")
    parser.add_argument("--batch-size", type=int)
    return parser.parse_args()


def targets_from_rows(rows: list[dict[str, str]]) -> np.ndarray:
    return np.asarray([[float(row[field]) for field in TARGET_FIELDS] for row in rows], dtype=np.float32)


def calibrate_thresholds(targets: np.ndarray, probabilities: np.ndarray) -> dict[str, float]:
    thresholds: dict[str, float] = {}
    candidates = np.linspace(0.10, 0.90, 81)
    for index, label in enumerate(LABELS):
        known = targets[:, index] >= 0.0
        y_true = targets[known, index].astype(np.int32)
        y_score = probabilities[known, index]
        if len(np.unique(y_true)) < 2:
            thresholds[label] = 0.5
            continue
        scored = [
            (float(f1_score(y_true, y_score >= threshold, zero_division=0)), -abs(float(threshold) - 0.5), float(threshold))
            for threshold in candidates
        ]
        thresholds[label] = max(scored)[2]
    return thresholds


def evaluate_known_targets(
    targets: np.ndarray,
    probabilities: np.ndarray,
    thresholds: dict[str, float],
) -> dict[str, Any]:
    per_class: dict[str, dict[str, float | int]] = {}
    f1_values: list[float] = []
    known_correct = 0
    known_total = 0
    for index, label in enumerate(LABELS):
        known = targets[:, index] >= 0.0
        y_true = targets[known, index].astype(np.int32)
        y_pred = (probabilities[known, index] >= thresholds[label]).astype(np.int32)
        precision = float(precision_score(y_true, y_pred, zero_division=0))
        recall = float(recall_score(y_true, y_pred, zero_division=0))
        f1 = float(f1_score(y_true, y_pred, zero_division=0))
        per_class[label] = {
            "threshold": thresholds[label],
            "known_count": int(known.sum()),
            "positive_count": int(y_true.sum()),
            "precision": precision,
            "recall": recall,
            "f1": f1,
        }
        if y_true.sum() > 0:
            f1_values.append(f1)
        known_correct += int((y_true == y_pred).sum())
        known_total += len(y_true)

    fully_known = np.all(targets >= 0.0, axis=1)
    threshold_array = np.asarray([thresholds[label] for label in LABELS], dtype=np.float32)
    predictions = (probabilities >= threshold_array).astype(np.int32)
    exact_match = None
    if fully_known.any():
        exact_match = float(np.mean(np.all(predictions[fully_known] == targets[fully_known].astype(np.int32), axis=1)))
    return {
        "known_label_accuracy": known_correct / max(known_total, 1),
        "macro_f1_positive_classes": float(np.mean(f1_values)) if f1_values else 0.0,
        "fully_known_samples": int(fully_known.sum()),
        "fully_known_exact_match": exact_match,
        "per_class": per_class,
    }


def predict_dataset(
    model: tf.keras.Model,
    manifest_path: Path,
    image_size: int,
    batch_size: int,
    seed: int,
) -> tuple[list[dict[str, str]], np.ndarray, np.ndarray]:
    rows = read_manifest(manifest_path)
    dataset = build_multilabel_dataset(manifest_path, image_size, batch_size, False, seed)
    probabilities = model.predict(dataset, verbose=1)
    return rows, targets_from_rows(rows), probabilities


def main() -> None:
    args = parse_args()
    config = load_json(resolve_project_path(args.config))
    image_size = int(config["image_size"])
    batch_size = args.batch_size or int(config["training"]["batch_size"])
    seed = int(config["seed"])
    manifest_dir = resolve_project_path(args.manifest_dir or config["manifest_dir"])
    output_dir = resolve_project_path(args.output_dir or f"{config['output_dir']}/metrics")
    output_dir.mkdir(parents=True, exist_ok=True)
    model = tf.keras.models.load_model(resolve_project_path(args.model), compile=False)

    _, val_targets, val_probabilities = predict_dataset(
        model, manifest_dir / "val.csv", image_size, batch_size, seed
    )
    thresholds = calibrate_thresholds(val_targets, val_probabilities)
    test_rows, test_targets, test_probabilities = predict_dataset(
        model, manifest_dir / "test.csv", image_size, batch_size, seed
    )
    metrics = evaluate_known_targets(test_targets, test_probabilities, thresholds)
    metrics["thresholds_calibrated_on"] = str(manifest_dir / "val.csv")
    metrics["evaluated_on"] = str(manifest_dir / "test.csv")
    write_json(output_dir / "thresholds.json", thresholds)
    write_json(output_dir / "eval_metrics.json", metrics)

    threshold_array = np.asarray([thresholds[label] for label in LABELS], dtype=np.float32)
    predictions = test_probabilities >= threshold_array
    with (output_dir / "predictions_test.csv").open("w", encoding="utf-8", newline="") as handle:
        fieldnames = [
            "image_path",
            "source_dataset",
            "actual_known_labels",
            "predicted_labels",
            *LABELS,
        ]
        writer = csv.DictWriter(handle, fieldnames=fieldnames)
        writer.writeheader()
        for row, target, predicted, probability in zip(
            test_rows, test_targets, predictions, test_probabilities
        ):
            actual = [
                f"{label}={int(target[index])}"
                for index, label in enumerate(LABELS)
                if target[index] >= 0.0
            ]
            detected = [label for index, label in enumerate(LABELS) if predicted[index]]
            writer.writerow(
                {
                    "image_path": row["image_path"],
                    "source_dataset": row["source_dataset"],
                    "actual_known_labels": ";".join(actual),
                    "predicted_labels": ";".join(detected),
                    **{label: f"{float(probability[index]):.8f}" for index, label in enumerate(LABELS)},
                }
            )
    print(
        f"known_accuracy={metrics['known_label_accuracy']:.4f}, "
        f"macro_f1={metrics['macro_f1_positive_classes']:.4f}, thresholds={thresholds}"
    )


if __name__ == "__main__":
    main()
