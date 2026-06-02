#!/usr/bin/env python3
"""Train a CIFAKE-style MobileNetV2 classifier and export TensorFlow Lite.

Expected output contract for Android:
- input: float32 tensor [1, 224, 224, 3], normalized to MobileNetV2 range [-1, 1]
- output: one sigmoid float, interpreted as FAKE probability
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
from dataclasses import asdict, dataclass
from datetime import datetime
from pathlib import Path
from typing import Iterable

os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")

import tensorflow as tf


IMAGE_EXTENSIONS = {".bmp", ".gif", ".jpeg", ".jpg", ".png", ".webp"}
REPO_ROOT = Path(__file__).resolve().parents[1]


@dataclass
class DatasetLayout:
    train_dir: str
    validation_dir: str | None
    test_dir: str | None
    class_names: list[str]
    validation_split: float | None


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Train MobileNetV2 on CIFAKE-style REAL/FAKE folders and export TFLite.",
    )
    parser.add_argument(
        "--data-dir",
        type=Path,
        default=REPO_ROOT / "ml" / "datasets" / "cifake",
        help="Dataset root. Supports train/test folders or direct REAL/FAKE folders.",
    )
    parser.add_argument("--train-dir", type=Path, default=None, help="Optional explicit train folder.")
    parser.add_argument("--validation-dir", type=Path, default=None, help="Optional explicit validation folder.")
    parser.add_argument("--test-dir", type=Path, default=None, help="Optional explicit test folder.")
    parser.add_argument("--output-dir", type=Path, default=REPO_ROOT / "ml" / "runs", help="Run output root.")
    parser.add_argument("--run-name", default=None, help="Run folder name. Defaults to timestamp.")
    parser.add_argument("--image-size", type=int, default=224)
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--epochs", type=int, default=10)
    parser.add_argument("--fine-tune-epochs", type=int, default=5)
    parser.add_argument("--fine-tune-at", type=int, default=100, help="MobileNetV2 layer index to start unfreezing.")
    parser.add_argument("--validation-split", type=float, default=0.2)
    parser.add_argument("--learning-rate", type=float, default=1e-3)
    parser.add_argument("--fine-tune-learning-rate", type=float, default=1e-5)
    parser.add_argument("--dropout", type=float, default=0.25)
    parser.add_argument("--patience", type=int, default=4)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument(
        "--weights",
        choices=("imagenet", "none"),
        default="imagenet",
        help="Use 'none' when offline or training fully from scratch.",
    )
    parser.add_argument(
        "--tflite",
        choices=("float32", "float16", "dynamic", "both"),
        default="both",
        help="Which TFLite artifact to export.",
    )
    parser.add_argument(
        "--android-model-format",
        choices=("float32", "float16", "dynamic"),
        default="float32",
        help="Artifact copied to app/src/main/assets/model.tflite when --copy-to-android is set.",
    )
    parser.add_argument("--copy-to-android", action="store_true", help="Copy selected TFLite to Android assets.")
    parser.add_argument(
        "--android-assets-dir",
        type=Path,
        default=REPO_ROOT / "app" / "src" / "main" / "assets",
    )
    parser.add_argument("--no-augment", action="store_true", help="Disable geometric image augmentation.")
    parser.add_argument("--class-balance", action="store_true", help="Apply simple inverse-frequency class weights.")
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    tf.keras.utils.set_random_seed(args.seed)

    run_dir = create_run_dir(args.output_dir, args.run_name)
    layout = resolve_dataset_layout(args)
    save_json(run_dir / "dataset_layout.json", asdict(layout))

    train_raw, validation_raw, test_raw = create_datasets(args, layout)
    class_counts = count_images(Path(layout.train_dir), layout.class_names)
    save_json(run_dir / "class_counts.json", class_counts)

    train_ds = prepare_dataset(train_raw, args, training=True)
    validation_ds = prepare_dataset(validation_raw, args, training=False) if validation_raw else None
    test_ds = prepare_dataset(test_raw, args, training=False) if test_raw else None

    model, base_model = build_model(args)
    class_weight = make_class_weight(class_counts) if args.class_balance else None

    history = train_initial_model(model, train_ds, validation_ds, class_weight, run_dir, args)
    if args.fine_tune_epochs > 0:
        fine_tune_model(model, base_model, train_ds, validation_ds, class_weight, run_dir, args, history)

    keras_path = run_dir / "model.keras"
    model.save(keras_path)

    metrics = evaluate_model(model, validation_ds, test_ds)
    save_json(run_dir / "metrics.json", metrics)
    write_labels(run_dir / "labels.txt", layout.class_names)
    write_metadata(run_dir / "metadata.json", args, layout, metrics)

    tflite_paths = export_tflite(model, run_dir, args)
    if args.copy_to_android:
        copy_to_android_assets(tflite_paths, args)

    print("\nTraining complete.")
    print(f"Run directory: {run_dir}")
    print(f"Keras model:   {keras_path}")
    for name, path in tflite_paths.items():
        print(f"TFLite {name}: {path}")


def create_run_dir(output_root: Path, run_name: str | None) -> Path:
    name = run_name or datetime.now().strftime("cifake_%Y%m%d_%H%M%S")
    run_dir = output_root / name
    run_dir.mkdir(parents=True, exist_ok=False)
    return run_dir


def resolve_dataset_layout(args: argparse.Namespace) -> DatasetLayout:
    data_dir = args.data_dir.resolve()
    train_dir = (args.train_dir or first_existing(data_dir, ("train", "training")) or data_dir).resolve()
    validation_dir = (
        args.validation_dir
        or first_existing(data_dir, ("validation", "valid", "val"))
        or first_existing(train_dir.parent, ("validation", "valid", "val"))
    )
    test_dir = args.test_dir or first_existing(data_dir, ("test", "testing")) or first_existing(train_dir.parent, ("test", "testing"))

    if validation_dir is not None:
        validation_dir = validation_dir.resolve()
    if test_dir is not None:
        test_dir = test_dir.resolve()

    class_names = ordered_class_names(train_dir)
    validation_split = None if validation_dir else args.validation_split
    if validation_split is not None and not (0.0 < validation_split < 1.0):
        raise ValueError("--validation-split must be between 0 and 1 when no validation directory is provided.")

    return DatasetLayout(
        train_dir=str(train_dir),
        validation_dir=str(validation_dir) if validation_dir else None,
        test_dir=str(test_dir) if test_dir else None,
        class_names=class_names,
        validation_split=validation_split,
    )


def first_existing(base: Path, names: Iterable[str]) -> Path | None:
    for name in names:
        candidate = base / name
        if candidate.is_dir():
            return candidate
    return None


def ordered_class_names(directory: Path) -> list[str]:
    if not directory.is_dir():
        raise FileNotFoundError(f"Dataset directory not found: {directory}")

    children = [child.name for child in directory.iterdir() if child.is_dir()]
    real = find_class_folder(children, "real")
    fake = find_class_folder(children, "fake")
    if not real or not fake:
        raise ValueError(
            "Dataset folders must contain REAL and FAKE class directories. "
            f"Checked: {directory}"
        )
    return [real, fake]


def find_class_folder(names: list[str], expected: str) -> str | None:
    for name in names:
        if name.lower() == expected:
            return name
    return None


def create_datasets(
    args: argparse.Namespace,
    layout: DatasetLayout,
) -> tuple[tf.data.Dataset, tf.data.Dataset | None, tf.data.Dataset | None]:
    train_dir = Path(layout.train_dir)
    validation_dir = Path(layout.validation_dir) if layout.validation_dir else None
    test_dir = Path(layout.test_dir) if layout.test_dir else None
    image_size = (args.image_size, args.image_size)

    common_kwargs = {
        "labels": "inferred",
        "label_mode": "binary",
        "class_names": layout.class_names,
        "image_size": image_size,
        "batch_size": args.batch_size,
        "seed": args.seed,
    }

    if validation_dir is None:
        train_ds = tf.keras.utils.image_dataset_from_directory(
            train_dir,
            validation_split=layout.validation_split,
            subset="training",
            shuffle=True,
            **common_kwargs,
        )
        validation_ds = tf.keras.utils.image_dataset_from_directory(
            train_dir,
            validation_split=layout.validation_split,
            subset="validation",
            shuffle=False,
            **common_kwargs,
        )
    else:
        train_ds = tf.keras.utils.image_dataset_from_directory(
            train_dir,
            shuffle=True,
            **common_kwargs,
        )
        validation_ds = tf.keras.utils.image_dataset_from_directory(
            validation_dir,
            shuffle=False,
            **common_kwargs,
        )

    test_ds = None
    if test_dir is not None and test_dir.exists():
        test_ds = tf.keras.utils.image_dataset_from_directory(
            test_dir,
            shuffle=False,
            **common_kwargs,
        )

    return train_ds, validation_ds, test_ds


def prepare_dataset(ds: tf.data.Dataset, args: argparse.Namespace, training: bool) -> tf.data.Dataset:
    autotune = tf.data.AUTOTUNE
    augmentation = tf.keras.Sequential(
        [
            tf.keras.layers.RandomFlip("horizontal"),
            tf.keras.layers.RandomRotation(0.04),
            tf.keras.layers.RandomZoom(0.08),
        ],
        name="training_augmentation",
    )

    def preprocess(images: tf.Tensor, labels: tf.Tensor) -> tuple[tf.Tensor, tf.Tensor]:
        images = tf.cast(images, tf.float32)
        if training and not args.no_augment:
            images = augmentation(images, training=True)
        images = tf.keras.applications.mobilenet_v2.preprocess_input(images)
        return images, labels

    return ds.map(preprocess, num_parallel_calls=autotune).prefetch(autotune)


def build_model(args: argparse.Namespace) -> tuple[tf.keras.Model, tf.keras.Model]:
    weights = None if args.weights == "none" else "imagenet"
    inputs = tf.keras.Input(shape=(args.image_size, args.image_size, 3), name="normalized_image")
    base_model = tf.keras.applications.MobileNetV2(
        input_shape=(args.image_size, args.image_size, 3),
        include_top=False,
        weights=weights,
    )
    base_model.trainable = False

    x = base_model(inputs, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D(name="global_average_pooling")(x)
    x = tf.keras.layers.Dropout(args.dropout, name="dropout")(x)
    outputs = tf.keras.layers.Dense(1, activation="sigmoid", name="fake_probability")(x)
    model = tf.keras.Model(inputs, outputs, name="cifake_mobilenetv2")
    compile_model(model, args.learning_rate)
    return model, base_model


def compile_model(model: tf.keras.Model, learning_rate: float) -> None:
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=learning_rate),
        loss=tf.keras.losses.BinaryCrossentropy(),
        metrics=[
            tf.keras.metrics.BinaryAccuracy(name="accuracy"),
            tf.keras.metrics.AUC(name="auc"),
            tf.keras.metrics.Precision(name="precision"),
            tf.keras.metrics.Recall(name="recall"),
        ],
    )


def train_initial_model(
    model: tf.keras.Model,
    train_ds: tf.data.Dataset,
    validation_ds: tf.data.Dataset | None,
    class_weight: dict[int, float] | None,
    run_dir: Path,
    args: argparse.Namespace,
) -> tf.keras.callbacks.History:
    callbacks = make_callbacks(run_dir, args)
    return model.fit(
        train_ds,
        validation_data=validation_ds,
        epochs=args.epochs,
        class_weight=class_weight,
        callbacks=callbacks,
    )


def fine_tune_model(
    model: tf.keras.Model,
    base_model: tf.keras.Model,
    train_ds: tf.data.Dataset,
    validation_ds: tf.data.Dataset | None,
    class_weight: dict[int, float] | None,
    run_dir: Path,
    args: argparse.Namespace,
    initial_history: tf.keras.callbacks.History,
) -> tf.keras.callbacks.History:
    base_model.trainable = True
    for layer in base_model.layers[: args.fine_tune_at]:
        layer.trainable = False
    for layer in base_model.layers:
        if isinstance(layer, tf.keras.layers.BatchNormalization):
            layer.trainable = False

    compile_model(model, args.fine_tune_learning_rate)
    initial_epoch = len(initial_history.epoch)
    return model.fit(
        train_ds,
        validation_data=validation_ds,
        epochs=initial_epoch + args.fine_tune_epochs,
        initial_epoch=initial_epoch,
        class_weight=class_weight,
        callbacks=make_callbacks(run_dir, args, append_csv=True),
    )


def make_callbacks(
    run_dir: Path,
    args: argparse.Namespace,
    append_csv: bool = False,
) -> list[tf.keras.callbacks.Callback]:
    return [
        tf.keras.callbacks.ModelCheckpoint(
            filepath=run_dir / "best.keras",
            monitor="val_auc",
            mode="max",
            save_best_only=True,
        ),
        tf.keras.callbacks.EarlyStopping(
            monitor="val_auc",
            mode="max",
            patience=args.patience,
            restore_best_weights=True,
        ),
        tf.keras.callbacks.ReduceLROnPlateau(
            monitor="val_loss",
            mode="min",
            factor=0.3,
            patience=max(1, args.patience // 2),
            min_lr=1e-7,
        ),
        tf.keras.callbacks.CSVLogger(run_dir / "training_history.csv", append=append_csv),
    ]


def count_images(directory: Path, class_names: list[str]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for class_name in class_names:
        class_dir = directory / class_name
        counts[class_name] = sum(
            1
            for path in class_dir.rglob("*")
            if path.is_file() and path.suffix.lower() in IMAGE_EXTENSIONS
        )
    return counts


def make_class_weight(class_counts: dict[str, int]) -> dict[int, float]:
    counts = list(class_counts.values())
    if any(count == 0 for count in counts):
        return {}
    total = sum(counts)
    return {
        index: total / (len(counts) * count)
        for index, count in enumerate(counts)
    }


def evaluate_model(
    model: tf.keras.Model,
    validation_ds: tf.data.Dataset | None,
    test_ds: tf.data.Dataset | None,
) -> dict[str, dict[str, float]]:
    metrics: dict[str, dict[str, float]] = {}
    if validation_ds is not None:
        metrics["validation"] = to_float_dict(model.evaluate(validation_ds, return_dict=True))
    if test_ds is not None:
        metrics["test"] = to_float_dict(model.evaluate(test_ds, return_dict=True))
    return metrics


def to_float_dict(values: dict[str, float]) -> dict[str, float]:
    return {key: float(value) for key, value in values.items()}


def export_tflite(
    model: tf.keras.Model,
    run_dir: Path,
    args: argparse.Namespace,
) -> dict[str, Path]:
    requested = ["float32", "float16"] if args.tflite == "both" else [args.tflite]
    outputs: dict[str, Path] = {}
    for quantization in requested:
        converter = tf.lite.TFLiteConverter.from_keras_model(model)
        if quantization == "float16":
            converter.optimizations = [tf.lite.Optimize.DEFAULT]
            converter.target_spec.supported_types = [tf.float16]
        elif quantization == "dynamic":
            converter.optimizations = [tf.lite.Optimize.DEFAULT]

        tflite_model = converter.convert()
        output_path = run_dir / f"model_{quantization}.tflite"
        output_path.write_bytes(tflite_model)
        outputs[quantization] = output_path
    return outputs


def copy_to_android_assets(tflite_paths: dict[str, Path], args: argparse.Namespace) -> None:
    selected = tflite_paths.get(args.android_model_format)
    if selected is None and len(tflite_paths) == 1:
        selected = next(iter(tflite_paths.values()))
    if selected is None:
        available = ", ".join(tflite_paths.keys())
        raise ValueError(
            f"--android-model-format {args.android_model_format!r} was not exported. "
            f"Available: {available}"
        )

    args.android_assets_dir.mkdir(parents=True, exist_ok=True)
    destination = args.android_assets_dir / "model.tflite"
    shutil.copy2(selected, destination)
    print(f"Copied Android model: {destination}")


def write_labels(path: Path, class_names: list[str]) -> None:
    path.write_text("\n".join(class_names) + "\n", encoding="utf-8")


def write_metadata(
    path: Path,
    args: argparse.Namespace,
    layout: DatasetLayout,
    metrics: dict[str, dict[str, float]],
) -> None:
    metadata = {
        "created_at": datetime.now().isoformat(timespec="seconds"),
        "architecture": "MobileNetV2 transfer learning",
        "input": {
            "shape": [1, args.image_size, args.image_size, 3],
            "dtype": "float32",
            "normalization": "MobileNetV2 preprocess_input range [-1, 1]",
        },
        "output": {
            "shape": [1, 1],
            "activation": "sigmoid",
            "meaning": "probability of FAKE class",
        },
        "layout": asdict(layout),
        "metrics": metrics,
    }
    save_json(path, metadata)


def save_json(path: Path, data: object) -> None:
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
