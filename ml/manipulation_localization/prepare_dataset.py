from __future__ import annotations

import argparse
import csv
import hashlib
import random
import re
import shutil
from collections import Counter
from dataclasses import dataclass
from pathlib import Path

from PIL import Image


IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".tif", ".tiff", ".webp"}
SPLITS = ("train", "val", "test")


@dataclass(frozen=True)
class Sample:
    image_path: Path
    mask_path: Path | None
    label: str
    source: str
    group_id: str


def build_parser() -> argparse.ArgumentParser:
    project_root = Path(__file__).resolve().parents[2]
    raw_root = project_root / "ml" / "datasets" / "raw"
    parser = argparse.ArgumentParser(description="Prepare RGB images and binary manipulation masks.")
    parser.add_argument("--casia-root", type=Path, default=raw_root / "casia")
    parser.add_argument("--comofod-root", type=Path, default=raw_root / "CoMoFoD_small_v2")
    parser.add_argument(
        "--output-root",
        type=Path,
        default=project_root / "ml" / "datasets" / "prepared" / "manipulation_localization",
    )
    parser.add_argument("--image-size", type=int, default=192)
    parser.add_argument("--max-per-source-label", type=int, default=0)
    parser.add_argument("--seed", type=int, default=42)
    return parser


def main() -> None:
    args = build_parser().parse_args()
    samples, skipped = scan_casia(args.casia_root)
    comofod, comofod_skipped = scan_comofod(args.comofod_root)
    samples.extend(comofod)
    skipped += comofod_skipped
    samples = limit_samples(samples, args.max_per_source_label, args.seed)

    if not samples:
        raise SystemExit("No image/mask pairs were found.")

    if args.output_root.exists():
        shutil.rmtree(args.output_root)
    for split in SPLITS:
        (args.output_root / split / "images").mkdir(parents=True, exist_ok=True)
        (args.output_root / split / "masks").mkdir(parents=True, exist_ok=True)

    rows: list[dict[str, str | int]] = []
    counts: Counter[tuple[str, str, str]] = Counter()
    for index, sample in enumerate(samples, start=1):
        split = split_for(sample.group_id)
        name = output_name(sample)
        image_output = args.output_root / split / "images" / f"{name}.jpg"
        mask_output = args.output_root / split / "masks" / f"{name}.png"
        try:
            image, mask = prepare_pair(sample, args.image_size)
            image.save(image_output, format="JPEG", quality=95, subsampling=0)
            mask.save(mask_output, format="PNG")
        except Exception as error:
            skipped += 1
            print(f"[skip] {sample.image_path}: {error}")
            continue

        counts[(split, sample.source, sample.label)] += 1
        rows.append(
            {
                "split": split,
                "source": sample.source,
                "label": sample.label,
                "group_id": sample.group_id,
                "original_path": str(sample.image_path.resolve()),
                "mask_path": str(sample.mask_path.resolve()) if sample.mask_path else "",
                "prepared_image": str(image_output.resolve()),
                "prepared_mask": str(mask_output.resolve()),
                "image_size": args.image_size,
            },
        )
        if index % 500 == 0:
            print(f"[prepare] {index}/{len(samples)}")

    write_manifest(args.output_root / "manifest.csv", rows)
    print(f"[prepared] {len(rows)} pairs, {skipped} skipped")
    for split in SPLITS:
        for source in ("casia2", "comofod"):
            authentic = counts[(split, source, "authentic")]
            tampered = counts[(split, source, "tampered")]
            print(f"[count] {split:5} {source:7} authentic={authentic:4} tampered={tampered:4}")


def scan_casia(root: Path) -> tuple[list[Sample], int]:
    authentic_root = root / "Au"
    tampered_root = root / "Tp"
    mask_root = root / "CASIA 2 Groundtruth"
    samples: list[Sample] = []
    skipped = 0

    for path in iter_images(authentic_root):
        samples.append(Sample(path, None, "authentic", "casia2", f"casia-au-{path.stem}"))
    for path in iter_images(tampered_root):
        mask = mask_root / f"{path.stem}_gt.png"
        if not mask.exists():
            skipped += 1
            continue
        samples.append(Sample(path, mask, "tampered", "casia2", f"casia-tp-{path.stem}"))

    print(f"[scan] CASIA2 pairs={len(samples)} skipped={skipped}")
    return samples, skipped


def scan_comofod(root: Path) -> tuple[list[Sample], int]:
    samples: list[Sample] = []
    skipped = 0
    pattern = re.compile(r"^(\d+)_(O|F)(?:_|$)", re.IGNORECASE)
    for path in iter_images(root):
        match = pattern.match(path.stem)
        if not match:
            continue
        sample_id, kind = match.groups()
        label = "authentic" if kind.upper() == "O" else "tampered"
        mask = None if label == "authentic" else root / f"{sample_id}_B.png"
        if mask is not None and not mask.exists():
            skipped += 1
            continue
        samples.append(Sample(path, mask, label, "comofod", f"comofod-{sample_id}"))

    print(f"[scan] CoMoFoD pairs={len(samples)} skipped={skipped}")
    return samples, skipped


def iter_images(root: Path) -> list[Path]:
    if not root.exists():
        return []
    return sorted(path for path in root.rglob("*") if path.is_file() and path.suffix.lower() in IMAGE_EXTENSIONS)


def limit_samples(samples: list[Sample], limit: int, seed: int) -> list[Sample]:
    if limit <= 0:
        return samples
    rng = random.Random(seed)
    buckets: dict[tuple[str, str], list[Sample]] = {}
    for sample in samples:
        buckets.setdefault((sample.source, sample.label), []).append(sample)
    selected: list[Sample] = []
    for key, bucket in sorted(buckets.items()):
        rng.shuffle(bucket)
        chosen = bucket[:limit]
        selected.extend(chosen)
        print(f"[limit] {key[0]} {key[1]}: {len(chosen)}/{len(bucket)}")
    return sorted(selected, key=lambda sample: (sample.source, sample.group_id, sample.image_path.name))


def split_for(group_id: str) -> str:
    value = int(hashlib.sha1(group_id.encode("utf-8")).hexdigest()[:8], 16) % 100
    if value < 70:
        return "train"
    if value < 85:
        return "val"
    return "test"


def prepare_pair(sample: Sample, image_size: int) -> tuple[Image.Image, Image.Image]:
    with Image.open(sample.image_path) as opened:
        source_image = opened.convert("RGB")
    if sample.mask_path is None:
        source_mask = Image.new("L", source_image.size, 0)
    else:
        with Image.open(sample.mask_path) as opened_mask:
            source_mask = opened_mask.convert("L")
        if source_mask.size != source_image.size:
            source_mask = source_mask.resize(source_image.size, Image.Resampling.NEAREST)
        source_mask = source_mask.point(lambda value: 255 if value >= 128 else 0)

    scale = min(image_size / source_image.width, image_size / source_image.height)
    resized_size = (
        max(1, round(source_image.width * scale)),
        max(1, round(source_image.height * scale)),
    )
    resized_image = source_image.resize(resized_size, Image.Resampling.LANCZOS)
    resized_mask = source_mask.resize(resized_size, Image.Resampling.NEAREST)
    left = (image_size - resized_size[0]) // 2
    top = (image_size - resized_size[1]) // 2
    image_canvas = Image.new("RGB", (image_size, image_size), (127, 127, 127))
    mask_canvas = Image.new("L", (image_size, image_size), 0)
    image_canvas.paste(resized_image, (left, top))
    mask_canvas.paste(resized_mask, (left, top))
    return image_canvas, mask_canvas


def output_name(sample: Sample) -> str:
    digest = hashlib.sha1(str(sample.image_path).encode("utf-8")).hexdigest()[:10]
    stem = re.sub(r"[^a-zA-Z0-9_-]+", "_", sample.image_path.stem)[:80]
    return f"{sample.source}_{sample.label}_{stem}_{digest}"


def write_manifest(path: Path, rows: list[dict[str, str | int]]) -> None:
    fields = [
        "split",
        "source",
        "label",
        "group_id",
        "original_path",
        "mask_path",
        "prepared_image",
        "prepared_mask",
        "image_size",
    ]
    with path.open("w", newline="", encoding="utf-8-sig") as output:
        writer = csv.DictWriter(output, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


if __name__ == "__main__":
    main()

