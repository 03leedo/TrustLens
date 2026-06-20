from __future__ import annotations

import argparse
import csv
import json
import os
from datetime import datetime
from pathlib import Path

os.environ.setdefault("TF_USE_LEGACY_KERAS", "1")

import numpy as np
import tensorflow as tf


def build_parser() -> argparse.ArgumentParser:
    project_root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser(description="Train a lightweight RGB manipulation localizer.")
    parser.add_argument(
        "--data-root",
        type=Path,
        default=project_root / "ml" / "datasets" / "prepared" / "manipulation_localization",
    )
    parser.add_argument("--run-root", type=Path, default=project_root / "ml" / "runs" / "manipulation_localization")
    parser.add_argument("--run-name", type=str, default=None)
    parser.add_argument("--image-size", type=int, default=192)
    parser.add_argument("--batch-size", type=int, default=16)
    parser.add_argument("--epochs", type=int, default=8)
    parser.add_argument("--fine-tune-epochs", type=int, default=3)
    parser.add_argument("--learning-rate", type=float, default=1e-3)
    parser.add_argument("--fine-tune-learning-rate", type=float, default=2e-5)
    parser.add_argument("--patience", type=int, default=3)
    parser.add_argument("--seed", type=int, default=42)
    return parser


def main() -> None:
    args = build_parser().parse_args()
    tf.keras.utils.set_random_seed(args.seed)
    manifest = read_manifest(args.data_root / "manifest.csv")
    run_dir = make_run_dir(args.run_root, args.run_name)
    print(f"[run] {run_dir}")

    datasets = {
        split: make_dataset(manifest, split, args, training=split == "train")
        for split in ("train", "val", "test")
    }
    model, backbone = build_model(args.image_size)
    compile_model(model, args.learning_rate)
    callbacks = make_callbacks(run_dir, args)
    model.fit(
        datasets["train"],
        validation_data=datasets["val"],
        epochs=args.epochs,
        callbacks=callbacks,
    )

    if args.fine_tune_epochs > 0:
        backbone.trainable = True
        for layer in backbone.layers[:-35]:
            layer.trainable = False
        compile_model(model, args.fine_tune_learning_rate)
        model.fit(
            datasets["train"],
            validation_data=datasets["val"],
            initial_epoch=args.epochs,
            epochs=args.epochs + args.fine_tune_epochs,
            callbacks=callbacks,
        )

    checkpoint = run_dir / "checkpoint.keras"
    if checkpoint.exists():
        model = tf.keras.models.load_model(str(checkpoint))
    model.save(str(run_dir / "best_model.keras"))
    metrics = evaluate(model, datasets["val"], datasets["test"])
    (run_dir / "metrics.json").write_text(json.dumps(metrics, indent=2), encoding="utf-8")
    (args.run_root / "latest_run.txt").write_text(str(run_dir.resolve()), encoding="utf-8")
    print(f"[test] image_auc={metrics['test']['image_auc']:.4f} image_f1={metrics['test']['image_f1']:.4f}")
    print(f"[test] mask_iou={metrics['test']['mask_iou']:.4f} mask_f1={metrics['test']['mask_f1']:.4f}")
    print(f"[threshold] {metrics['image_threshold']:.2f}")


def read_manifest(path: Path) -> list[dict[str, str]]:
    if not path.exists():
        raise SystemExit(f"Manifest not found: {path}")
    with path.open("r", encoding="utf-8-sig", newline="") as source:
        return list(csv.DictReader(source))


def make_run_dir(run_root: Path, run_name: str | None) -> Path:
    run_name = run_name or datetime.now().strftime("%Y%m%d-%H%M%S")
    run_dir = run_root / run_name
    run_dir.mkdir(parents=True, exist_ok=True)
    return run_dir


def make_dataset(
    rows: list[dict[str, str]],
    split: str,
    args: argparse.Namespace,
    training: bool,
) -> tf.data.Dataset:
    selected = [row for row in rows if row["split"] == split]
    if not selected:
        raise SystemExit(f"No samples in split: {split}")
    images = [row["prepared_image"] for row in selected]
    masks = [row["prepared_mask"] for row in selected]
    labels = [1.0 if row["label"] == "tampered" else 0.0 for row in selected]
    print(f"[data] {split}: {len(selected)} pairs, tampered={sum(labels):.0f}")

    dataset = tf.data.Dataset.from_tensor_slices((images, masks, labels))
    if training:
        dataset = dataset.shuffle(len(selected), seed=args.seed, reshuffle_each_iteration=True)
    dataset = dataset.map(
        lambda image, mask, label: load_pair(image, mask, label, args.image_size),
        num_parallel_calls=tf.data.AUTOTUNE,
    )
    if training:
        dataset = dataset.map(augment_pair, num_parallel_calls=tf.data.AUTOTUNE)
    return dataset.batch(args.batch_size).prefetch(tf.data.AUTOTUNE)


def load_pair(image_path: tf.Tensor, mask_path: tf.Tensor, label: tf.Tensor, image_size: int):
    image = tf.io.decode_jpeg(tf.io.read_file(image_path), channels=3)
    mask = tf.io.decode_png(tf.io.read_file(mask_path), channels=1)
    image = tf.image.resize(image, (image_size, image_size), method="bilinear")
    mask = tf.image.resize(mask, (image_size, image_size), method="nearest")
    image = tf.cast(image, tf.float32) / 127.5 - 1.0
    mask = tf.cast(mask > 127, tf.float32)
    return image, {"mask": mask, "image_score": tf.reshape(tf.cast(label, tf.float32), (1,))}


def augment_pair(image: tf.Tensor, labels: dict[str, tf.Tensor]):
    mask = labels["mask"]
    if_flip = tf.random.uniform(()) > 0.5
    image = tf.cond(if_flip, lambda: tf.image.flip_left_right(image), lambda: image)
    mask = tf.cond(if_flip, lambda: tf.image.flip_left_right(mask), lambda: mask)
    if_vertical = tf.random.uniform(()) > 0.8
    image = tf.cond(if_vertical, lambda: tf.image.flip_up_down(image), lambda: image)
    mask = tf.cond(if_vertical, lambda: tf.image.flip_up_down(mask), lambda: mask)
    image = tf.image.random_brightness(image, 0.08)
    image = tf.image.random_contrast(image, 0.9, 1.1)
    image = tf.clip_by_value(image, -1.0, 1.0)
    return image, {"mask": mask, "image_score": labels["image_score"]}


def conv_block(x: tf.Tensor, filters: int, name: str) -> tf.Tensor:
    x = tf.keras.layers.SeparableConv2D(filters, 3, padding="same", use_bias=False, name=f"{name}_conv1")(x)
    x = tf.keras.layers.BatchNormalization(name=f"{name}_bn1")(x)
    x = tf.keras.layers.ReLU(name=f"{name}_relu1")(x)
    x = tf.keras.layers.SeparableConv2D(filters, 3, padding="same", use_bias=False, name=f"{name}_conv2")(x)
    x = tf.keras.layers.BatchNormalization(name=f"{name}_bn2")(x)
    return tf.keras.layers.ReLU(name=f"{name}_relu2")(x)


def decoder_block(x: tf.Tensor, skip: tf.Tensor | None, filters: int, name: str) -> tf.Tensor:
    x = tf.keras.layers.UpSampling2D(2, interpolation="bilinear", name=f"{name}_up")(x)
    if skip is not None:
        x = tf.keras.layers.Concatenate(name=f"{name}_concat")([x, skip])
    return conv_block(x, filters, name)


def build_model(image_size: int) -> tuple[tf.keras.Model, tf.keras.Model]:
    inputs = tf.keras.Input((image_size, image_size, 3), name="image")
    backbone = tf.keras.applications.MobileNetV3Small(
        include_top=False,
        weights="imagenet",
        input_tensor=inputs,
        include_preprocessing=False,
    )
    backbone.trainable = False
    skip_96 = backbone.get_layer("re_lu").output
    skip_48 = backbone.get_layer("expanded_conv/project/BatchNorm").output
    skip_24 = backbone.get_layer("expanded_conv_2/Add").output
    skip_12 = backbone.get_layer("expanded_conv_7/Add").output
    deep = backbone.output

    image_features = tf.keras.layers.GlobalAveragePooling2D(name="image_pool")(deep)
    image_features = tf.keras.layers.Dropout(0.25, name="image_dropout")(image_features)
    image_score = tf.keras.layers.Dense(1, activation="sigmoid", name="image_score")(image_features)

    x = decoder_block(deep, skip_12, 96, "decoder_12")
    x = decoder_block(x, skip_24, 64, "decoder_24")
    x = decoder_block(x, skip_48, 48, "decoder_48")
    x = decoder_block(x, skip_96, 32, "decoder_96")
    x = decoder_block(x, None, 16, "decoder_192")
    mask = tf.keras.layers.Conv2D(1, 1, activation="sigmoid", name="mask")(x)
    model = tf.keras.Model(inputs=inputs, outputs={"mask": mask, "image_score": image_score}, name="manipulation_localizer")
    return model, backbone


def compile_model(model: tf.keras.Model, learning_rate: float) -> None:
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate),
        loss={
            "mask": tf.keras.losses.BinaryFocalCrossentropy(
                apply_class_balancing=True,
                alpha=0.8,
                gamma=2.0,
            ),
            "image_score": tf.keras.losses.BinaryCrossentropy(),
        },
        loss_weights={"mask": 1.0, "image_score": 0.6},
        metrics={
            "mask": [tf.keras.metrics.BinaryIoU(target_class_ids=[1], threshold=0.5, name="iou")],
            "image_score": [
                tf.keras.metrics.AUC(name="auc"),
                tf.keras.metrics.BinaryAccuracy(name="accuracy"),
            ],
        },
    )


def make_callbacks(run_dir: Path, args: argparse.Namespace) -> list[tf.keras.callbacks.Callback]:
    return [
        tf.keras.callbacks.ModelCheckpoint(
            str(run_dir / "checkpoint.keras"),
            monitor="val_loss",
            mode="min",
            save_best_only=True,
        ),
        tf.keras.callbacks.EarlyStopping(
            monitor="val_loss",
            mode="min",
            patience=args.patience,
            restore_best_weights=True,
        ),
        tf.keras.callbacks.CSVLogger(str(run_dir / "training_log.csv"), append=True),
    ]


def collect_predictions(model: tf.keras.Model, dataset: tf.data.Dataset):
    image_truth: list[np.ndarray] = []
    image_scores: list[np.ndarray] = []
    pixel_counts = np.zeros(3, dtype=np.float64)  # tp, fp, fn
    for images, labels in dataset:
        outputs = model.predict(images, verbose=0)
        truth_mask = labels["mask"].numpy() >= 0.5
        pred_mask = outputs["mask"] >= 0.5
        pixel_counts[0] += np.logical_and(truth_mask, pred_mask).sum()
        pixel_counts[1] += np.logical_and(~truth_mask, pred_mask).sum()
        pixel_counts[2] += np.logical_and(truth_mask, ~pred_mask).sum()
        image_truth.append(labels["image_score"].numpy().reshape(-1))
        image_scores.append(outputs["image_score"].reshape(-1))
    return np.concatenate(image_truth), np.concatenate(image_scores), pixel_counts


def evaluate(model: tf.keras.Model, val_ds: tf.data.Dataset, test_ds: tf.data.Dataset) -> dict:
    val_truth, val_scores, _ = collect_predictions(model, val_ds)
    threshold = best_threshold(val_truth, val_scores)
    test_truth, test_scores, pixel_counts = collect_predictions(model, test_ds)
    return {
        "image_threshold": threshold,
        "validation": classification_metrics(val_truth, val_scores, threshold),
        "test": {
            **classification_metrics(test_truth, test_scores, threshold),
            **segmentation_metrics(pixel_counts),
        },
    }


def best_threshold(truth: np.ndarray, scores: np.ndarray) -> float:
    candidates = np.arange(0.20, 0.81, 0.01)
    ranked = [
        (classification_metrics(truth, scores, float(value))["image_balanced_accuracy"], float(value))
        for value in candidates
    ]
    return max(ranked)[1]


def classification_metrics(truth: np.ndarray, scores: np.ndarray, threshold: float) -> dict[str, float]:
    pred = scores >= threshold
    positive = truth >= 0.5
    tp = float(np.logical_and(pred, positive).sum())
    fp = float(np.logical_and(pred, ~positive).sum())
    fn = float(np.logical_and(~pred, positive).sum())
    tn = float(np.logical_and(~pred, ~positive).sum())
    precision = tp / max(1.0, tp + fp)
    recall = tp / max(1.0, tp + fn)
    specificity = tn / max(1.0, tn + fp)
    f1 = 2 * precision * recall / max(1e-7, precision + recall)
    auc_metric = tf.keras.metrics.AUC()
    auc_metric.update_state(truth, scores)
    return {
        "image_auc": float(auc_metric.result().numpy()),
        "image_accuracy": (tp + tn) / max(1.0, tp + fp + fn + tn),
        "image_balanced_accuracy": (recall + specificity) / 2,
        "image_precision": precision,
        "image_recall": recall,
        "image_specificity": specificity,
        "image_f1": f1,
    }


def segmentation_metrics(counts: np.ndarray) -> dict[str, float]:
    tp, fp, fn = counts
    iou = tp / max(1.0, tp + fp + fn)
    precision = tp / max(1.0, tp + fp)
    recall = tp / max(1.0, tp + fn)
    f1 = 2 * precision * recall / max(1e-7, precision + recall)
    return {"mask_iou": float(iou), "mask_precision": float(precision), "mask_recall": float(recall), "mask_f1": float(f1)}


if __name__ == "__main__":
    main()
