from __future__ import annotations

import argparse
from pathlib import Path

import tensorflow as tf

from src.constants import LABELS
from src.dataset import build_dataset
from src.model import build_model, compile_model, unfreeze_backbone_tail
from src.utils import load_json, resolve_project_path, set_global_seed, write_json


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Train MobileNetV3Small for image-condition classification.")
    parser.add_argument("--config", default="ml/image_condition/configs/image_condition_config.json")
    parser.add_argument("--manifest-dir", help="Override the manifest directory.")
    parser.add_argument("--output-dir", help="Override training output directory.")
    parser.add_argument("--head-epochs", type=int, help="Override frozen-backbone epochs.")
    parser.add_argument("--fine-tune-epochs", type=int, help="Override fine-tuning epochs.")
    parser.add_argument("--batch-size", type=int, help="Override batch size.")
    parser.add_argument("--no-imagenet", action="store_true", help="Initialize the backbone randomly.")
    return parser.parse_args()


def merge_histories(histories: list[tf.keras.callbacks.History]) -> dict[str, list[float]]:
    merged: dict[str, list[float]] = {}
    for history in histories:
        for key, values in history.history.items():
            merged.setdefault(key, []).extend(float(value) for value in values)
    return merged


def callbacks(output_dir: Path, patience: int, stage: str) -> list[tf.keras.callbacks.Callback]:
    return [
        tf.keras.callbacks.ModelCheckpoint(
            output_dir / f"{stage}_best_epoch_{{epoch:02d}}.weights.h5",
            monitor="val_loss",
            mode="min",
            save_best_only=True,
            save_weights_only=True,
        ),
        tf.keras.callbacks.EarlyStopping(
            monitor="val_loss",
            mode="min",
            patience=patience,
            restore_best_weights=True,
        ),
        tf.keras.callbacks.ReduceLROnPlateau(
            monitor="val_loss",
            mode="min",
            factor=0.3,
            patience=max(1, patience // 2),
            min_lr=1e-7,
        ),
        tf.keras.callbacks.CSVLogger(output_dir / "training_log.csv", append=True),
        tf.keras.callbacks.TerminateOnNaN(),
    ]


def main() -> None:
    args = parse_args()
    config = load_json(resolve_project_path(args.config))
    training = config["training"]
    seed = int(config["seed"])
    set_global_seed(seed)
    image_size = int(config["image_size"])
    batch_size = args.batch_size or int(training["batch_size"])
    head_epochs = args.head_epochs if args.head_epochs is not None else int(training["head_epochs"])
    fine_tune_epochs = (
        args.fine_tune_epochs if args.fine_tune_epochs is not None else int(training["fine_tune_epochs"])
    )
    manifest_dir = resolve_project_path(args.manifest_dir or config["manifest_dir"])
    output_dir = resolve_project_path(args.output_dir or f"{config['output_dir']}/checkpoints")
    output_dir.mkdir(parents=True, exist_ok=True)

    train_dataset = build_dataset(manifest_dir / "train.csv", image_size, batch_size, True, seed)
    val_dataset = build_dataset(manifest_dir / "val.csv", image_size, batch_size, False, seed)
    weights = None if args.no_imagenet else "imagenet"
    model, backbone = build_model(
        image_size=image_size,
        num_classes=len(LABELS),
        dropout=float(training["dropout"]),
        weights=weights,
    )
    histories: list[tf.keras.callbacks.History] = []
    if head_epochs > 0:
        compile_model(model, float(training["head_learning_rate"]))
        histories.append(
            model.fit(
                train_dataset,
                validation_data=val_dataset,
                epochs=head_epochs,
                callbacks=callbacks(output_dir, int(training["early_stopping_patience"]), "head"),
            )
        )

    if fine_tune_epochs > 0:
        unfreeze_backbone_tail(backbone, int(training["fine_tune_layers"]))
        compile_model(model, float(training["fine_tune_learning_rate"]))
        initial_epoch = sum(len(history.epoch) for history in histories)
        histories.append(
            model.fit(
                train_dataset,
                validation_data=val_dataset,
                initial_epoch=initial_epoch,
                epochs=initial_epoch + fine_tune_epochs,
                callbacks=callbacks(output_dir, int(training["early_stopping_patience"]), "finetune"),
            )
        )

    if not histories:
        raise ValueError("At least one of head_epochs or fine_tune_epochs must be greater than zero.")
    # EarlyStopping restores the best weights for the final stage. Save the
    # deployable archive once, avoiding repeated in-place .keras writes that
    # can intermittently fail on Windows filesystems.
    model.save(output_dir / "best_model.keras")
    model.save(output_dir / "last_model.keras")
    write_json(output_dir / "history.json", merge_histories(histories))
    write_json(
        output_dir / "run_config.json",
        {
            "labels": list(LABELS),
            "image_size": image_size,
            "input_range": [-1.0, 1.0],
            "batch_size": batch_size,
            "head_epochs": head_epochs,
            "fine_tune_epochs": fine_tune_epochs,
            "backbone_weights": weights,
            "seed": seed,
        },
    )
    print(f"Saved training artifacts to {output_dir}")


if __name__ == "__main__":
    main()
