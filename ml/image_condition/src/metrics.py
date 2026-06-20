from __future__ import annotations

from typing import Any

import numpy as np
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix, f1_score


def classification_metrics(
    y_true: np.ndarray,
    probabilities: np.ndarray,
    labels: tuple[str, ...],
) -> tuple[dict[str, Any], np.ndarray, np.ndarray]:
    predictions = np.argmax(probabilities, axis=1)
    report = classification_report(
        y_true,
        predictions,
        labels=list(range(len(labels))),
        target_names=list(labels),
        output_dict=True,
        zero_division=0,
    )
    payload: dict[str, Any] = {
        "accuracy": float(accuracy_score(y_true, predictions)),
        "macro_f1": float(f1_score(y_true, predictions, average="macro", zero_division=0)),
        "weighted_f1": float(f1_score(y_true, predictions, average="weighted", zero_division=0)),
        "per_class": {label: report[label] for label in labels},
    }
    matrix = confusion_matrix(y_true, predictions, labels=list(range(len(labels))))
    return payload, matrix, predictions
