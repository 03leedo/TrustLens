from __future__ import annotations

from pathlib import Path
from typing import Iterable

import numpy as np
import tensorflow as tf

from .constants import LABELS
from .dataset import read_manifest
from .utils import PROJECT_ROOT


TARGET_FIELDS = tuple(f"target_{label}" for label in LABELS)


def manifest_arrays(path: str | Path) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    rows = read_manifest(path)
    if not rows:
        raise ValueError(f"Manifest is empty: {path}")
    paths: list[str] = []
    targets: list[list[float]] = []
    weights: list[float] = []
    for row in rows:
        image_path = Path(row["image_path"])
        if not image_path.is_absolute():
            image_path = PROJECT_ROOT / image_path
        paths.append(str(image_path))
        targets.append([float(row[field]) for field in TARGET_FIELDS])
        weights.append(float(row.get("sample_weight", "1.0")))
    return (
        np.asarray(paths),
        np.asarray(targets, dtype=np.float32),
        np.asarray(weights, dtype=np.float32),
    )


def _decode(
    path: tf.Tensor,
    targets: tf.Tensor,
    weight: tf.Tensor,
    image_size: int,
) -> tuple[tf.Tensor, tf.Tensor, tf.Tensor]:
    encoded = tf.io.read_file(path)
    image = tf.io.decode_image(encoded, channels=3, expand_animations=False)
    image.set_shape([None, None, 3])
    image = tf.image.resize(image, (image_size, image_size), antialias=True)
    image = tf.cast(image, tf.float32) / 127.5 - 1.0
    targets.set_shape([len(LABELS)])
    return image, targets, weight


def _augment(
    image: tf.Tensor,
    targets: tf.Tensor,
    weight: tf.Tensor,
    image_size: int,
) -> tuple[tf.Tensor, tf.Tensor, tf.Tensor]:
    image = tf.image.random_flip_left_right(image)
    source_size = image_size + 8
    image = tf.image.resize(image, (source_size, source_size), antialias=True)
    image = tf.image.random_crop(image, (image_size, image_size, 3))
    return image, targets, weight


def build_multilabel_dataset(
    manifest_path: str | Path,
    image_size: int,
    batch_size: int,
    training: bool,
    seed: int,
) -> tf.data.Dataset:
    paths, targets, weights = manifest_arrays(manifest_path)
    dataset = tf.data.Dataset.from_tensor_slices((paths, targets, weights))
    if training:
        dataset = dataset.shuffle(len(paths), seed=seed, reshuffle_each_iteration=True)
    dataset = dataset.map(
        lambda path, target, weight: _decode(path, target, weight, image_size),
        num_parallel_calls=tf.data.AUTOTUNE,
    )
    if training:
        dataset = dataset.map(
            lambda image, target, weight: _augment(image, target, weight, image_size),
            num_parallel_calls=tf.data.AUTOTUNE,
        )
    return dataset.batch(batch_size).prefetch(tf.data.AUTOTUNE)


def iter_preprocessed_images(
    manifest_path: str | Path,
    image_size: int,
    limit: int | None = None,
) -> Iterable[tuple[str, np.ndarray, np.ndarray]]:
    paths, targets, _ = manifest_arrays(manifest_path)
    total = len(paths) if limit is None else min(len(paths), limit)
    for path, target in zip(paths[:total], targets[:total]):
        encoded = tf.io.read_file(path)
        image = tf.io.decode_image(encoded, channels=3, expand_animations=False)
        image = tf.image.resize(image, (image_size, image_size), antialias=True)
        array = (tf.cast(image, tf.float32) / 127.5 - 1.0).numpy()
        yield str(path), array, target
