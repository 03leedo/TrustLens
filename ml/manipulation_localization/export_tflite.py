from __future__ import annotations

import argparse
import json
import os
from pathlib import Path

os.environ.setdefault("TF_USE_LEGACY_KERAS", "1")

import tensorflow as tf


def build_parser() -> argparse.ArgumentParser:
    project_root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser(description="Export the manipulation localizer to TFLite.")
    parser.add_argument("--run-root", type=Path, default=project_root / "ml" / "runs" / "manipulation_localization")
    parser.add_argument("--run-dir", type=Path, default=None)
    parser.add_argument(
        "--output",
        type=Path,
        default=project_root / "app" / "src" / "main" / "assets" / "manipulation_localizer.tflite",
    )
    parser.add_argument("--quantization", choices=["float32", "dynamic"], default="dynamic")
    return parser


def main() -> None:
    args = build_parser().parse_args()
    run_dir = args.run_dir or latest_run(args.run_root)
    model = tf.keras.models.load_model(str(run_dir / "best_model.keras"))
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    if args.quantization == "dynamic":
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
    content = converter.convert()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(content)

    metrics = json.loads((run_dir / "metrics.json").read_text(encoding="utf-8"))
    config = {
        "image_size": int(model.input_shape[1]),
        "image_threshold": metrics["image_threshold"],
        "normalization": "[-1,1]",
        "mask_threshold": 0.5,
    }
    config_path = args.output.with_name("manipulation_localizer_config.json")
    config_path.write_text(json.dumps(config, indent=2), encoding="utf-8")
    validate(args.output)
    print(f"[export] {args.output} ({len(content):,} bytes)")
    print(f"[config] {config_path}")


def latest_run(run_root: Path) -> Path:
    latest_file = run_root / "latest_run.txt"
    if not latest_file.exists():
        raise SystemExit(f"Latest run file not found: {latest_file}")
    return Path(latest_file.read_text(encoding="utf-8").strip())


def validate(path: Path) -> None:
    interpreter = tf.lite.Interpreter(model_path=str(path))
    print(f"[tflite] input={interpreter.get_input_details()[0]['shape']}")
    for detail in interpreter.get_output_details():
        print(f"[tflite] output index={detail['index']} name={detail['name']} shape={detail['shape']} dtype={detail['dtype']}")


if __name__ == "__main__":
    main()

