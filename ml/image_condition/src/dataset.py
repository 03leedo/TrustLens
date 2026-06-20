from __future__ import annotations

import csv
from pathlib import Path
from typing import Iterable

import numpy as np
import tensorflow as tf

from .utils import PROJECT_ROOT


def read_manifest(path: str | Path) -> list[dict[str, str]]:
    with Path(path).open("r", encoding="utf-8-sig", newline="") as handle:
        return list(csv.DictReader(handle))


def manifest_arrays(path: str | Path) -> tuple[np.ndarray, np.ndarray]:
    rows = read_manifest(path)
    if not rows:
        raise ValueError(f"Manifest is empty: {path}")
    image_paths = []
    labels = []
    for row in rows:
        image_path = Path(row["image_path"])
        if not image_path.is_absolute():
            image_path = PROJECT_ROOT / image_path
        image_paths.append(str(image_path))
        labels.append(int(row["label_index"]))
    return np.asarray(image_paths), np.asarray(labels, dtype=np.int32)


def _decode(path: tf.Tensor, label: tf.Tensor, image_size: int) -> tuple[tf.Tensor, tf.Tensor]:
    encoded = tf.io.read_file(path)
    image = tf.io.decode_image(encoded, channels=3, expand_animations=False)
    image.set_shape([None, None, 3])
    image = tf.image.resize(image, (image_size, image_size), antialias=True)
    image = tf.cast(image, tf.float32) / 127.5 - 1.0
    return image, label


def _augment(image: tf.Tensor, label: tf.Tensor, image_size: int) -> tuple[tf.Tensor, tf.Tensor]:
    image = tf.image.random_flip_left_right(image)
    # A small resize-and-crop acts as translation/zoom augmentation without
    # putting training-only random operators inside the exported model.
    crop_source_size = image_size + 8
    image = tf.image.resize(image, (crop_source_size, crop_source_size), antialias=True)
    image = tf.image.random_crop(image, (image_size, image_size, 3))
    return image, label


def build_dataset(
    manifest_path: str | Path,
    image_size: int,
    batch_size: int,
    training: bool,
    seed: int,
) -> tf.data.Dataset:
    paths, labels = manifest_arrays(manifest_path)
    dataset = tf.data.Dataset.from_tensor_slices((paths, labels))
    if training:
        dataset = dataset.shuffle(len(paths), seed=seed, reshuffle_each_iteration=True)
    dataset = dataset.map(
        lambda path, label: _decode(path, label, image_size),
        num_parallel_calls=tf.data.AUTOTUNE,
    )
    if training:
        dataset = dataset.map(
            lambda image, label: _augment(image, label, image_size),
            num_parallel_calls=tf.data.AUTOTUNE,
        )
    dataset = dataset.batch(batch_size).prefetch(tf.data.AUTOTUNE)
    return dataset


def iter_preprocessed_images(
    manifest_path: str | Path,
    image_size: int,
    limit: int | None = None,
) -> Iterable[tuple[str, np.ndarray, int]]:
    paths, labels = manifest_arrays(manifest_path)
    total = len(paths) if limit is None else min(len(paths), limit)
    for path, label in zip(paths[:total], labels[:total]):
        encoded = tf.io.read_file(path)
        image = tf.io.decode_image(encoded, channels=3, expand_animations=False)
        image = tf.image.resize(image, (image_size, image_size), antialias=True)
        array = (tf.cast(image, tf.float32) / 127.5 - 1.0).numpy()
        yield str(path), array, int(label)
