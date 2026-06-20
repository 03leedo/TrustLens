from __future__ import annotations

import argparse
import csv
import hashlib
import re
import shutil
from collections import Counter
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps, UnidentifiedImageError
from tqdm import tqdm

from src.constants import LABELS
from src.dataset import read_manifest
from src.multilabel_dataset import TARGET_FIELDS
from src.transforms import apply_camera_shake, apply_mixed_exposure_low_light, center_crop_resize
from src.utils import PROJECT_ROOT, load_json, project_relative, resolve_project_path, write_json


MANIFEST_FIELDS = (
    "image_path",
    "sample_id",
    "source_dataset",
    "source_group",
    "source_path",
    "transform_type",
    "split",
    "sample_weight",
    *TARGET_FIELDS,
)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Prepare mixed real/synthetic multi-label condition data.")
    parser.add_argument("--config", default="ml/image_condition/configs/image_condition_v2_config.json")
    parser.add_argument("--overwrite", action="store_true")
    parser.add_argument("--reuse-prepared", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    return parser.parse_args()


def safe_replace_directory(path: Path) -> None:
    resolved = path.resolve()
    processed_root = (PROJECT_ROOT / "ml" / "datasets" / "processed").resolve()
    if resolved == processed_root or processed_root not in resolved.parents:
        raise ValueError(f"Refusing to replace unsafe output path: {resolved}")
    if resolved.exists():
        shutil.rmtree(resolved)


def write_manifest(path: Path, rows: list[dict[str, object]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=MANIFEST_FIELDS)
        writer.writeheader()
        writer.writerows(rows)


def target_values(**values: float) -> dict[str, float]:
    targets = {label: -1.0 for label in LABELS}
    targets.update(values)
    return targets


def fully_known_target(label: str) -> dict[str, float]:
    targets = {name: 0.0 for name in LABELS}
    targets["normal" if label == "normal" else label] = 1.0
    return targets


def row_with_targets(
    *,
    image_path: str | Path,
    sample_id: str,
    source_dataset: str,
    source_group: str,
    source_path: str,
    transform_type: str,
    split: str,
    sample_weight: float,
    targets: dict[str, float],
) -> dict[str, object]:
    row: dict[str, object] = {
        "image_path": project_relative(image_path),
        "sample_id": sample_id,
        "source_dataset": source_dataset,
        "source_group": source_group,
        "source_path": source_path,
        "transform_type": transform_type,
        "split": split,
        "sample_weight": f"{sample_weight:.4f}",
    }
    row.update({f"target_{label}": f"{targets[label]:.1f}" for label in LABELS})
    return row


def numeric_id(path: Path) -> str:
    matches = re.findall(r"\d+", path.stem)
    return matches[-1].lstrip("0") or "0" if matches else path.stem


def deterministic_rng(seed: int, value: str) -> np.random.Generator:
    digest = hashlib.sha256(f"{seed}:{value}".encode("utf-8")).digest()
    return np.random.default_rng(int.from_bytes(digest[:8], "little", signed=False))


def discover_lol_pairs(lol_root: Path, partition: str) -> list[tuple[str, Path, Path]]:
    low_dir = lol_root / "Real_captured" / partition / "Low"
    normal_dir = lol_root / "Real_captured" / partition / "Normal"
    if not low_dir.is_dir() or not normal_dir.is_dir():
        raise FileNotFoundError(f"LOL-v2 Real_captured/{partition} folders not found below {lol_root}")
    low_by_id = {numeric_id(path): path for path in low_dir.iterdir() if path.is_file()}
    normal_by_id = {numeric_id(path): path for path in normal_dir.iterdir() if path.is_file()}
    shared = sorted(low_by_id.keys() & normal_by_id.keys(), key=lambda value: int(value) if value.isdigit() else value)
    if not shared:
        raise RuntimeError(f"No LOL-v2 pairs found in {partition}")
    return [(pair_id, low_by_id[pair_id], normal_by_id[pair_id]) for pair_id in shared]


def discover_realblur(realblur_search_root: Path) -> tuple[Path, dict[str, list[tuple[str, Path, Path]]]]:
    roots = [
        path
        for path in realblur_search_root.iterdir()
        if path.is_dir() and path.name.lower().startswith("realblur-j")
    ]
    if len(roots) != 1:
        raise FileNotFoundError(f"Expected one RealBlur-J directory below {realblur_search_root}, found {len(roots)}")
    root = roots[0]
    scenes: dict[str, list[tuple[str, Path, Path]]] = {}
    for scene_dir in sorted(path for path in root.iterdir() if path.is_dir() and path.name.startswith("scene")):
        blur_dir = scene_dir / "blur"
        gt_dir = scene_dir / "gt"
        if not blur_dir.is_dir() or not gt_dir.is_dir():
            continue
        blur_by_id = {numeric_id(path): path for path in blur_dir.iterdir() if path.is_file()}
        gt_by_id = {numeric_id(path): path for path in gt_dir.iterdir() if path.is_file()}
        shared = sorted(blur_by_id.keys() & gt_by_id.keys(), key=lambda value: int(value) if value.isdigit() else value)
        if shared:
            scenes[scene_dir.name] = [(pair_id, blur_by_id[pair_id], gt_by_id[pair_id]) for pair_id in shared]
    if not scenes:
        raise RuntimeError(f"No RealBlur pairs found below {root}")
    return root, scenes


def split_realblur_scenes(
    scene_names: list[str],
    seed: int,
    train_ratio: float,
    val_ratio: float,
) -> dict[str, list[str]]:
    shuffled = scene_names.copy()
    np.random.default_rng(seed).shuffle(shuffled)
    train_count = int(round(len(shuffled) * train_ratio))
    val_count = int(round(len(shuffled) * val_ratio))
    if train_count + val_count >= len(shuffled):
        val_count = max(1, len(shuffled) - train_count - 1)
    return {
        "train": shuffled[:train_count],
        "val": shuffled[train_count : train_count + val_count],
        "test": shuffled[train_count + val_count :],
    }


def save_prepared(source: Path, output: Path, image_size: int, reuse_existing: bool = False) -> Image.Image:
    if reuse_existing and output.is_file():
        with Image.open(output) as existing:
            return existing.convert("RGB").copy()
    with Image.open(source) as opened:
        image = center_crop_resize(ImageOps.exif_transpose(opened), image_size)
    output.parent.mkdir(parents=True, exist_ok=True)
    image.save(output, format="JPEG", quality=95, subsampling=0, optimize=False)
    return image


def add_koniq_rows(
    manifests: dict[str, list[dict[str, object]]],
    koniq_manifest_dir: Path,
    output_root: Path,
    image_size: int,
    seed: int,
    reuse_existing: bool,
) -> dict[str, int]:
    counts: dict[str, int] = {}
    for split in manifests:
        rows = read_manifest(koniq_manifest_dir / f"{split}.csv")
        for source in rows:
            label = source["label"]
            manifests[split].append(
                row_with_targets(
                    image_path=source["image_path"],
                    sample_id=f"koniq:{source['original_id']}:{label}",
                    source_dataset="koniq_synthetic_v1",
                    source_group=f"koniq:{source['original_id']}",
                    source_path=source["source_path"],
                    transform_type=source["transform_type"],
                    split=split,
                    sample_weight=1.0,
                    targets=fully_known_target(label),
                )
            )
            if label != "normal":
                continue
            normal_path = resolve_project_path(source["image_path"])
            original_id = source["original_id"]
            low_output = output_root / split / "koniq_mixed_exposure" / "low" / f"{original_id}.jpg"
            combined_output = output_root / split / "koniq_mixed_exposure" / "low_blur" / f"{original_id}.jpg"
            if reuse_existing and low_output.is_file():
                with Image.open(low_output) as existing:
                    low_image = existing.convert("RGB").copy()
                low_transform_type = "mixed_exposure_low_light"
            else:
                with Image.open(normal_path) as opened:
                    base = center_crop_resize(ImageOps.exif_transpose(opened), image_size)
                low_transform = apply_mixed_exposure_low_light(
                    base, deterministic_rng(seed, f"koniq:{original_id}:mixed_low")
                )
                low_image = low_transform.image
                low_transform_type = low_transform.transform_type
                low_output.parent.mkdir(parents=True, exist_ok=True)
                low_image.save(low_output, format="JPEG", quality=95, subsampling=0, optimize=False)
            if reuse_existing and combined_output.is_file():
                combined_type = "camera_shake_blur"
            else:
                combined = apply_camera_shake(
                    low_image, deterministic_rng(seed, f"koniq:{original_id}:mixed_low_blur")
                )
                combined_type = combined.transform_type
                combined_output.parent.mkdir(parents=True, exist_ok=True)
                combined.image.save(combined_output, format="JPEG", quality=95, subsampling=0, optimize=False)
            manifests[split].extend(
                [
                    row_with_targets(
                        image_path=low_output,
                        sample_id=f"koniq:{original_id}:mixed_low",
                        source_dataset="koniq_mixed_exposure",
                        source_group=f"koniq:{original_id}",
                        source_path=source["source_path"],
                        transform_type=low_transform_type,
                        split=split,
                        sample_weight=1.2,
                        targets=fully_known_target("low_light"),
                    ),
                    row_with_targets(
                        image_path=combined_output,
                        sample_id=f"koniq:{original_id}:mixed_low_blur",
                        source_dataset="koniq_mixed_exposure_combined",
                        source_group=f"koniq:{original_id}",
                        source_path=source["source_path"],
                        transform_type=combined_type,
                        split=split,
                        sample_weight=1.1,
                        targets=target_values(
                            normal=0.0,
                            blurred=1.0,
                            noisy=0.0,
                            low_light=1.0,
                            overcompressed=0.0,
                            low_contrast=0.0,
                        ),
                    ),
                ]
            )
        counts[split] = len(rows)
    return counts


def main() -> None:
    args = parse_args()
    config = load_json(resolve_project_path(args.config))
    seed = int(config["seed"])
    image_size = int(config["image_size"])
    koniq_manifest_dir = resolve_project_path(config["koniq_manifest_dir"])
    lol_root = resolve_project_path(config["lol_root"])
    realblur_search_root = resolve_project_path(config["realblur_search_root"])
    output_root = resolve_project_path(config["processed_real_root"])
    manifest_dir = resolve_project_path(config["manifest_dir"])

    lol_train_pairs = discover_lol_pairs(lol_root, "Train")
    lol_test_pairs = discover_lol_pairs(lol_root, "Test")
    realblur_root, realblur_scenes = discover_realblur(realblur_search_root)
    realblur_split = config["realblur_split"]
    realblur_splits = split_realblur_scenes(
        sorted(realblur_scenes),
        seed,
        float(realblur_split["train"]),
        float(realblur_split["val"]),
    )

    shuffled_lol = lol_train_pairs.copy()
    np.random.default_rng(seed).shuffle(shuffled_lol)
    lol_train_count = int(round(len(shuffled_lol) * float(config["lol_train_val_ratio"])))
    lol_splits = {
        "train": shuffled_lol[:lol_train_count],
        "val": shuffled_lol[lol_train_count:],
        "test": lol_test_pairs,
    }

    discovery = {
        "lol_root": project_relative(lol_root),
        "lol_real_train_pairs": len(lol_train_pairs),
        "lol_real_test_pairs": len(lol_test_pairs),
        "realblur_root": project_relative(realblur_root),
        "realblur_scenes": len(realblur_scenes),
        "realblur_pairs": sum(len(rows) for rows in realblur_scenes.values()),
        "lol_split_pairs": {name: len(rows) for name, rows in lol_splits.items()},
        "realblur_split_scenes": {name: len(rows) for name, rows in realblur_splits.items()},
    }
    if args.dry_run:
        print(discovery)
        return

    if output_root.exists() and any(output_root.iterdir()):
        if not args.overwrite and not args.reuse_prepared:
            raise FileExistsError(f"Output directory is not empty: {output_root}. Pass --overwrite to replace it.")
        if args.overwrite:
            safe_replace_directory(output_root)
    output_root.mkdir(parents=True, exist_ok=True)
    manifest_dir.mkdir(parents=True, exist_ok=True)

    manifests: dict[str, list[dict[str, object]]] = {"train": [], "val": [], "test": []}
    koniq_counts = add_koniq_rows(
        manifests,
        koniq_manifest_dir,
        output_root,
        image_size,
        seed,
        args.reuse_prepared,
    )
    failures: list[dict[str, str]] = []

    for split, pairs in lol_splits.items():
        for pair_id, low_path, normal_path in tqdm(pairs, desc=f"LOL-v2 {split}"):
            group = f"lol_real:{pair_id}"
            low_output = output_root / split / "lol_v2" / "low" / f"{pair_id}.jpg"
            normal_output = output_root / split / "lol_v2" / "normal" / f"{pair_id}.jpg"
            combined_output = output_root / split / "lol_v2" / "low_blur" / f"{pair_id}.jpg"
            try:
                low_image = save_prepared(low_path, low_output, image_size, args.reuse_prepared)
                save_prepared(normal_path, normal_output, image_size, args.reuse_prepared)
                if args.reuse_prepared and combined_output.is_file():
                    combined_type = "camera_shake_blur"
                else:
                    combined = apply_camera_shake(low_image, deterministic_rng(seed, f"lol:{pair_id}:combined"))
                    combined_type = combined.transform_type
                    combined_output.parent.mkdir(parents=True, exist_ok=True)
                    combined.image.save(combined_output, format="JPEG", quality=95, subsampling=0, optimize=False)
            except (OSError, UnidentifiedImageError) as error:
                failures.append({"source": str(low_path), "error": str(error)})
                continue

            manifests[split].extend(
                [
                    row_with_targets(
                        image_path=low_output,
                        sample_id=f"lol:{pair_id}:low",
                        source_dataset="lol_v2_real",
                        source_group=group,
                        source_path=project_relative(low_path),
                        transform_type="real_low_light",
                        split=split,
                        sample_weight=1.5,
                        targets=target_values(normal=0.0, low_light=1.0),
                    ),
                    row_with_targets(
                        image_path=normal_output,
                        sample_id=f"lol:{pair_id}:normal",
                        source_dataset="lol_v2_real",
                        source_group=group,
                        source_path=project_relative(normal_path),
                        transform_type="paired_normal_light",
                        split=split,
                        sample_weight=1.0,
                        targets=target_values(normal=1.0, low_light=0.0),
                    ),
                    row_with_targets(
                        image_path=combined_output,
                        sample_id=f"lol:{pair_id}:low_blur",
                        source_dataset="lol_v2_real_combined",
                        source_group=group,
                        source_path=project_relative(low_path),
                        transform_type=combined_type,
                        split=split,
                        sample_weight=1.3,
                        targets=target_values(normal=0.0, blurred=1.0, low_light=1.0),
                    ),
                ]
            )

    for split, scene_names in realblur_splits.items():
        total_pairs = sum(len(realblur_scenes[name]) for name in scene_names)
        progress = tqdm(total=total_pairs, desc=f"RealBlur {split}")
        for scene_name in scene_names:
            for pair_id, blur_path, gt_path in realblur_scenes[scene_name]:
                group = f"realblur:{scene_name}"
                blur_output = output_root / split / "realblur_j" / scene_name / "blur" / f"{pair_id}.jpg"
                gt_output = output_root / split / "realblur_j" / scene_name / "gt" / f"{pair_id}.jpg"
                try:
                    save_prepared(blur_path, blur_output, image_size, args.reuse_prepared)
                    save_prepared(gt_path, gt_output, image_size, args.reuse_prepared)
                except (OSError, UnidentifiedImageError) as error:
                    failures.append({"source": str(blur_path), "error": str(error)})
                    progress.update(1)
                    continue
                manifests[split].extend(
                    [
                        row_with_targets(
                            image_path=blur_output,
                            sample_id=f"realblur:{scene_name}:{pair_id}:blur",
                            source_dataset="realblur_j",
                            source_group=group,
                            source_path=project_relative(blur_path),
                            transform_type="real_camera_blur",
                            split=split,
                            sample_weight=0.6,
                            targets=target_values(normal=0.0, blurred=1.0),
                        ),
                        row_with_targets(
                            image_path=gt_output,
                            sample_id=f"realblur:{scene_name}:{pair_id}:gt",
                            source_dataset="realblur_j",
                            source_group=group,
                            source_path=project_relative(gt_path),
                            transform_type="paired_sharp_reference",
                            split=split,
                            sample_weight=0.35,
                            targets=target_values(blurred=0.0),
                        ),
                    ]
                )
                progress.update(1)
        progress.close()

    for split, rows in manifests.items():
        write_manifest(manifest_dir / f"{split}.csv", rows)

    group_sets = {
        split: {str(row["source_group"]) for row in rows}
        for split, rows in manifests.items()
    }
    overlap = {
        "train_val": sorted(group_sets["train"] & group_sets["val"]),
        "train_test": sorted(group_sets["train"] & group_sets["test"]),
        "val_test": sorted(group_sets["val"] & group_sets["test"]),
    }
    report = {
        **discovery,
        "image_size": image_size,
        "seed": seed,
        "labels": list(LABELS),
        "unknown_target_value": -1.0,
        "koniq_samples": koniq_counts,
        "split_sample_counts": {name: len(rows) for name, rows in manifests.items()},
        "source_counts": {
            split: dict(Counter(str(row["source_dataset"]) for row in rows))
            for split, rows in manifests.items()
        },
        "source_group_overlap": overlap,
        "failures": failures,
    }
    write_json(manifest_dir / "dataset_report.json", report)
    print(f"Prepared mixed dataset: {report['split_sample_counts']}")


if __name__ == "__main__":
    main()
