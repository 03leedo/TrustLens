from __future__ import annotations

LABELS = (
    "normal",
    "blurred",
    "noisy",
    "low_light",
    "overcompressed",
    "low_contrast",
)

LABEL_TO_INDEX = {label: index for index, label in enumerate(LABELS)}

