from __future__ import annotations

import argparse
import csv
import sys
from pathlib import Path

from PIL import Image


IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".webp", ".tif", ".tiff"}


def build_parser() -> argparse.ArgumentParser:
    project_root = Path(__file__).resolve().parents[2]
    lar_root = project_root / "ml" / "external" / "LAR-IQA-main"
    parser = argparse.ArgumentParser(description="Run a small LAR-IQA inference probe on local images.")
    parser.add_argument("--lar-root", type=Path, default=lar_root)
    parser.add_argument(
        "--model-path",
        type=Path,
        default=lar_root / "pretrained" / "AIM_Training_2branche_MLP-Head.pt",
    )
    parser.add_argument("--image", type=Path, default=None)
    parser.add_argument("--image-dir", type=Path, default=project_root / "ml" / "datasets" / "raw" / "casia" / "Au")
    parser.add_argument("--limit", type=int, default=8)
    parser.add_argument(
        "--output",
        type=Path,
        default=project_root / "ml" / "runs" / "quality" / "lar_iqa_probe.csv",
    )
    return parser


def main() -> None:
    args = build_parser().parse_args()
    model = load_lar_model(args.lar_root, args.model_path)
    image_paths = collect_images(args.image, args.image_dir, args.limit)
    if not image_paths:
        raise SystemExit("No probe images found.")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=["image_path", "quality_score"])
        writer.writeheader()
        for image_path in image_paths:
            score = infer(model, image_path)
            writer.writerow({"image_path": str(image_path), "quality_score": score})
            print(f"[lar-iqa] {score:.4f} {image_path}")

    print(f"[output] {args.output}")


def load_lar_model(lar_root: Path, model_path: Path):
    if not lar_root.exists():
        raise SystemExit(f"LAR-IQA root not found: {lar_root}")
    if not model_path.exists():
        raise SystemExit(f"LAR-IQA model not found: {model_path}")

    try:
        import torch
    except ImportError as exc:
        raise SystemExit("Missing dependency: torch. Install LAR-IQA requirements first.") from exc

    sys.path.insert(0, str(lar_root))
    from models.mobilenet_merged import MobileNetMerged

    device = "cuda" if torch.cuda.is_available() else "cpu"
    model = MobileNetMerged()
    model.load_state_dict(torch.load(model_path, map_location=device))
    model.to(device)
    model.eval()
    return model, device


def collect_images(image: Path | None, image_dir: Path, limit: int) -> list[Path]:
    if image is not None:
        return [image] if image.exists() else []
    if not image_dir.exists():
        return []
    return [
        path for path in sorted(image_dir.rglob("*"))
        if path.is_file() and path.suffix.lower() in IMAGE_EXTENSIONS
    ][:limit]


def infer(model_state, image_path: Path) -> float:
    import torch
    from torchvision import transforms

    model, device = model_state
    image = Image.open(image_path).convert("RGB")
    authentic_transform = transforms.Compose(
        [
            transforms.Resize((384, 384)),
            transforms.ToTensor(),
            transforms.Normalize(mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225]),
        ],
    )
    synthetic_transform = transforms.Compose(
        [
            transforms.Resize((1280, 1280)),
            transforms.CenterCrop((1280, 1280)),
            transforms.ToTensor(),
            transforms.Normalize(mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225]),
        ],
    )
    authentic = authentic_transform(image).unsqueeze(0).to(device)
    synthetic = synthetic_transform(image).unsqueeze(0).to(device)
    with torch.no_grad():
        return float(model(authentic, synthetic).item())


if __name__ == "__main__":
    main()
