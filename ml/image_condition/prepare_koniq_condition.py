from __future__ import annotations

import argparse
import csv
import hashlib
import shutil
from collections import Counter
from pathlib import Path

import numpy as np
from PIL import Image, UnidentifiedImageError
from tqdm import tqdm

from src.constants import LABELS, LABEL_TO_INDEX
from src.transforms import apply_condition, center_crop_resize
from src.utils import PROJECT_ROOT, load_json, project_relative, resolve_project_path, write_json


SUPPORTED_EXTENSIONS = {".jpg", ".jpeg", ".png", ".webp"}
MANIFEST_FIELDS = (
    "image_path",
    "original_id",
    "source_path",
    "source_mos",
    "source_quality_factor",
    "label",
    "label_index",
    "transform_type",
    "transform_strength",
    "split",
)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Prepare a synthetic KonIQ-10k image-condition dataset.")
    parser.add_argument("--config", default="ml/image_condition/configs/image_condition_config.json")
    parser.add_argument("--num-originals", type=int, help="Override the total number of source images.")
    parser.add_argument("--output-root", help="Override processed dataset output directory.")
    parser.add_argument("--manifest-dir", help="Override manifest output directory.")
    parser.add_argument("--overwrite", action="store_true", help="Replace the selected output directory.")
    parser.add_argument("--dry-run", action="store_true", help="Validate and report without writing images.")
    return parser.parse_args()


def discover_koniq(raw_root: Path) -> tuple[Path, Path, Path, Path]:
    metadata_files = list(raw_root.rglob("koniq10k_scores_and_distributions.csv"))
    if len(metadata_files) != 1:
        raise FileNotFoundError(
            f"Expected exactly one KonIQ score CSV below {raw_root}, found {len(metadata_files)}"
        )
    metadata_path = metadata_files[0]
    dataset_root = metadata_path.parent
    indicator_path = dataset_root / "koniq10k_indicators.csv"
    if not indicator_path.is_file():
        raise FileNotFoundError(f"KonIQ indicator CSV not found: {indicator_path}")
    image_dirs = [
        directory
        for directory in dataset_root.rglob("*")
        if directory.is_dir() and any(file.suffix.lower() in SUPPORTED_EXTENSIONS for file in directory.iterdir())
    ]
    if not image_dirs:
        raise FileNotFoundError(f"No image directory found below {dataset_root}")
    image_dir = max(image_dirs, key=lambda path: sum(1 for file in path.iterdir() if file.is_file()))
    return dataset_root, image_dir, metadata_path, indicator_path


def load_candidates(
    image_dir: Path,
    metadata_path: Path,
    indicator_path: Path,
) -> tuple[list[dict[str, object]], dict[str, int]]:
    image_by_name = {
        file.name: file
        for file in image_dir.iterdir()
        if file.is_file() and file.suffix.lower() in SUPPORTED_EXTENSIONS
    }
    quality_by_id: dict[str, float] = {}
    with indicator_path.open("r", encoding="utf-8-sig", newline="") as handle:
        for row in csv.DictReader(handle):
            quality_by_id[row["image_id"]] = float(row["quality_factor"])
    candidates: list[dict[str, object]] = []
    metadata_names: set[str] = set()
    with metadata_path.open("r", encoding="utf-8-sig", newline="") as handle:
        for row in csv.DictReader(handle):
            name = row["image_name"]
            metadata_names.add(name)
            source_path = image_by_name.get(name)
            quality_factor = quality_by_id.get(Path(name).stem)
            if source_path is not None and quality_factor is not None:
                candidates.append(
                    {
                        "image_name": name,
                        "source_path": source_path,
                        "mos": float(row["MOS"]),
                        "quality_factor": quality_factor,
                    }
                )
    report = {
        "metadata_rows": len(metadata_names),
        "image_files": len(image_by_name),
        "matched_rows": len(candidates),
        "metadata_without_image": len(metadata_names - image_by_name.keys()),
        "images_without_metadata": len(image_by_name.keys() - metadata_names),
        "indicator_rows": len(quality_by_id),
        "metadata_without_indicator": len({Path(name).stem for name in metadata_names} - quality_by_id.keys()),
    }
    return candidates, report


def split_sources(
    selected: list[dict[str, object]],
    train_ratio: float,
    val_ratio: float,
) -> dict[str, list[dict[str, object]]]:
    count = len(selected)
    train_count = int(round(count * train_ratio))
    val_count = int(round(count * val_ratio))
    if train_count + val_count >= count:
        val_count = max(1, count - train_count - 1)
    return {
        "train": selected[:train_count],
        "val": selected[train_count : train_count + val_count],
        "test": selected[train_count + val_count :],
    }


def deterministic_rng(seed: int, original_id: str, label: str) -> np.random.Generator:
    digest = hashlib.sha256(f"{seed}:{original_id}:{label}".encode("utf-8")).digest()
    derived_seed = int.from_bytes(digest[:8], byteorder="little", signed=False)
    return np.random.default_rng(derived_seed)


def safe_replace_directory(path: Path) -> None:
    resolved = path.resolve()
    processed_root = (PROJECT_ROOT / "ml" / "datasets" / "processed").resolve()
    if resolved == processed_root or processed_root not in resolved.parents:
        raise ValueError(f"Refusing to replace an unsafe output path: {resolved}")
    if resolved.exists():
        shutil.rmtree(resolved)


def write_manifest(path: Path, rows: list[dict[str, object]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=MANIFEST_FIELDS)
        writer.writeheader()
        writer.writerows(rows)


def main() -> None:
    args = parse_args()
    config_path = resolve_project_path(args.config)
    config = load_json(config_path)
    seed = int(config["seed"])
    image_size = int(config["image_size"])
    num_originals = args.num_originals or int(config["num_originals_total"])
    raw_root = resolve_project_path(config["raw_search_root"])
    output_root = resolve_project_path(args.output_root or config["processed_root"])
    manifest_dir = resolve_project_path(args.manifest_dir or config["manifest_dir"])

    dataset_root, image_dir, metadata_path, indicator_path = discover_koniq(raw_root)
    candidates, integrity = load_candidates(image_dir, metadata_path, indicator_path)
    if not candidates:
        raise RuntimeError("No KonIQ images matched the score metadata.")

    mos_values = np.asarray([float(row["mos"]) for row in candidates], dtype=np.float64)
    min_quantile = float(config["normal_source_min_mos_quantile"])
    mos_threshold = float(np.quantile(mos_values, min_quantile))
    min_quality_factor = float(config["normal_source_min_quality_factor"])
    clean_pool = [
        row
        for row in candidates
        if float(row["mos"]) >= mos_threshold and float(row["quality_factor"]) >= min_quality_factor
    ]
    if num_originals > len(clean_pool):
        raise ValueError(
            f"Requested {num_originals} sources, but only {len(clean_pool)} meet MOS >= {mos_threshold:.4f} "
            f"and quality_factor >= {min_quality_factor:.1f}. Lower the source filters or sample count."
        )

    selection_rng = np.random.default_rng(seed)
    selection_rng.shuffle(clean_pool)
    selected = clean_pool[:num_originals]
    split_config = config["split"]
    splits = split_sources(selected, float(split_config["train"]), float(split_config["val"]))

    summary = {
        "dataset_root": project_relative(dataset_root),
        "image_dir": project_relative(image_dir),
        "metadata_path": project_relative(metadata_path),
        "indicator_path": project_relative(indicator_path),
        "integrity": integrity,
        "source_filter": {
            "mos_quantile": min_quantile,
            "mos_threshold": mos_threshold,
            "min_quality_factor": min_quality_factor,
            "eligible": len(clean_pool),
        },
        "selected_originals": len(selected),
        "expected_samples": len(selected) * len(LABELS),
        "split_original_counts": {name: len(rows) for name, rows in splits.items()},
        "labels": list(LABELS),
        "seed": seed,
        "image_size": image_size,
        "dry_run": bool(args.dry_run),
    }
    if args.dry_run:
        print(summary)
        return

    if output_root.exists() and any(output_root.iterdir()):
        if not args.overwrite:
            raise FileExistsError(f"Output directory is not empty: {output_root}. Pass --overwrite to replace it.")
        safe_replace_directory(output_root)
    output_root.mkdir(parents=True, exist_ok=True)

    manifests: dict[str, list[dict[str, object]]] = {name: [] for name in splits}
    failures: list[dict[str, str]] = []
    for split_name, split_rows in splits.items():
        for source in tqdm(split_rows, desc=f"Preparing {split_name}"):
            source_path = Path(source["source_path"])
            original_id = source_path.stem
            try:
                with Image.open(source_path) as opened:
                    base = center_crop_resize(opened, image_size)
            except (OSError, UnidentifiedImageError) as error:
                failures.append({"source_path": project_relative(source_path), "error": str(error)})
                continue

            for label in LABELS:
                rng = deterministic_rng(seed, original_id, label)
                transformed = apply_condition(base, label, rng)
                output_path = output_root / split_name / label / f"{original_id}_{label}.jpg"
                output_path.parent.mkdir(parents=True, exist_ok=True)
                # Every class receives the same final high-quality encoding. The
                # overcompressed class has an additional low-quality round-trip.
                transformed.image.save(output_path, format="JPEG", quality=95, subsampling=0, optimize=False)
                manifests[split_name].append(
                    {
                        "image_path": project_relative(output_path),
                        "original_id": original_id,
                        "source_path": project_relative(source_path),
                        "source_mos": f"{float(source['mos']):.8f}",
                        "source_quality_factor": f"{float(source['quality_factor']):.2f}",
                        "label": label,
                        "label_index": LABEL_TO_INDEX[label],
                        "transform_type": transformed.transform_type,
                        "transform_strength": transformed.transform_strength,
                        "split": split_name,
                    }
                )

    for split_name, rows in manifests.items():
        write_manifest(manifest_dir / f"{split_name}.csv", rows)

    source_sets = {
        split_name: {str(row["original_id"]) for row in rows}
        for split_name, rows in manifests.items()
    }
    overlap = {
        "train_val": sorted(source_sets["train"] & source_sets["val"]),
        "train_test": sorted(source_sets["train"] & source_sets["test"]),
        "val_test": sorted(source_sets["val"] & source_sets["test"]),
    }
    class_counts = {
        split_name: dict(Counter(str(row["label"]) for row in rows))
        for split_name, rows in manifests.items()
    }
    summary.update(
        {
            "actual_samples": sum(len(rows) for rows in manifests.values()),
            "split_sample_counts": {name: len(rows) for name, rows in manifests.items()},
            "class_counts": class_counts,
            "source_overlap": overlap,
            "failures": failures,
        }
    )
    write_json(manifest_dir / "dataset_report.json", summary)
    print(f"Prepared {summary['actual_samples']} samples from {len(selected)} sources at {output_root}")


if __name__ == "__main__":
    main()
