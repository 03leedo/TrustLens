from __future__ import annotations

import io
from dataclasses import dataclass

import cv2
import numpy as np
from PIL import Image, ImageEnhance, ImageFilter


@dataclass(frozen=True)
class TransformResult:
    image: Image.Image
    transform_type: str
    transform_strength: str


def center_crop_resize(image: Image.Image, size: int) -> Image.Image:
    image = image.convert("RGB")
    width, height = image.size
    side = min(width, height)
    left = (width - side) // 2
    top = (height - side) // 2
    cropped = image.crop((left, top, left + side, top + side))
    return cropped.resize((size, size), Image.Resampling.LANCZOS)


def _motion_blur(image: Image.Image, length: int, horizontal: bool) -> Image.Image:
    length = max(3, length | 1)
    kernel = np.zeros((length, length), dtype=np.float32)
    if horizontal:
        kernel[length // 2, :] = 1.0
    else:
        np.fill_diagonal(kernel, 1.0)
    kernel /= kernel.sum()
    array = np.asarray(image, dtype=np.uint8)
    filtered = cv2.filter2D(array, ddepth=-1, kernel=kernel, borderType=cv2.BORDER_REFLECT)
    return Image.fromarray(filtered, mode="RGB")


def _camera_shake_blur(image: Image.Image, rng: np.random.Generator) -> tuple[Image.Image, str]:
    """Apply a curved random-walk point spread function.

    A straight horizontal/diagonal kernel is a weak approximation of handheld
    camera motion. This random walk produces turns and small reversals while
    remaining deterministic for a supplied RNG.
    """
    size = int(rng.integers(11, 28)) | 1
    steps = int(rng.integers(8, 22))
    kernel = np.zeros((size, size), dtype=np.float32)
    point = np.asarray([size // 2, size // 2], dtype=np.float32)
    angle = float(rng.uniform(0.0, 2.0 * np.pi))
    points = [point.copy()]
    for _ in range(steps):
        angle += float(rng.normal(0.0, 0.48))
        distance = float(rng.uniform(0.55, 1.7))
        point += np.asarray([np.cos(angle), np.sin(angle)], dtype=np.float32) * distance
        point = np.clip(point, 1.0, float(size - 2))
        points.append(point.copy())
    for start, end in zip(points, points[1:]):
        cv2.line(
            kernel,
            tuple(np.round(start).astype(int)),
            tuple(np.round(end).astype(int)),
            color=1.0,
            thickness=1,
            lineType=cv2.LINE_AA,
        )
    kernel = cv2.GaussianBlur(kernel, (3, 3), sigmaX=0.55)
    total = float(kernel.sum())
    if total <= 0.0:
        kernel[size // 2, size // 2] = 1.0
        total = 1.0
    kernel /= total
    array = np.asarray(image, dtype=np.uint8)
    filtered = cv2.filter2D(array, ddepth=-1, kernel=kernel, borderType=cv2.BORDER_REFLECT)
    return Image.fromarray(filtered, mode="RGB"), f"size={size};steps={steps}"


def apply_camera_shake(image: Image.Image, rng: np.random.Generator) -> TransformResult:
    result, strength = _camera_shake_blur(image.convert("RGB"), rng)
    return TransformResult(result, "camera_shake_blur", strength)


def apply_mixed_exposure_low_light(image: Image.Image, rng: np.random.Generator) -> TransformResult:
    """Create a low-light scene while retaining localized bright sources.

    Phone night scenes often contain a screen, lamp, or window that remains
    bright even when a meaningful part of the frame is underexposed. The
    original uniform gamma transform does not cover that high-dynamic-range
    pattern.
    """
    array = np.asarray(image.convert("RGB"), dtype=np.float32) / 255.0
    luma = cv2.cvtColor(array, cv2.COLOR_RGB2GRAY)
    factor = float(rng.uniform(0.18, 0.48))
    gamma = float(rng.uniform(1.2, 1.75))
    dark = np.power(array, gamma) * factor

    threshold = float(np.quantile(luma, rng.uniform(0.68, 0.86)))
    width = max(0.06, 1.0 - threshold)
    highlight_mask = np.clip((luma - threshold) / width, 0.0, 1.0)
    highlight_mask = cv2.GaussianBlur(highlight_mask, (0, 0), sigmaX=float(rng.uniform(3.0, 9.0)))
    highlight_mask = np.power(np.clip(highlight_mask, 0.0, 1.0), float(rng.uniform(0.45, 0.85)))

    height, width_px = luma.shape
    yy, xx = np.mgrid[0:height, 0:width_px].astype(np.float32)
    center_x = float(rng.uniform(0.25, 0.75) * width_px)
    center_y = float(rng.uniform(0.25, 0.75) * height)
    radius_x = float(rng.uniform(0.45, 0.8) * width_px)
    radius_y = float(rng.uniform(0.45, 0.8) * height)
    vignette = np.clip(1.0 - ((xx - center_x) / radius_x) ** 2 - ((yy - center_y) / radius_y) ** 2, 0.0, 1.0)
    dark *= (0.55 + 0.45 * vignette[..., np.newaxis])

    preserve = float(rng.uniform(0.55, 0.95))
    bright = np.clip(array * float(rng.uniform(0.95, 1.35)), 0.0, 1.0)
    mask = (highlight_mask * preserve)[..., np.newaxis]
    output = dark * (1.0 - mask) + bright * mask
    if rng.random() < 0.5:
        sigma = float(rng.uniform(1.5, 5.0)) / 255.0
        output += rng.normal(0.0, sigma, size=output.shape)
    result = Image.fromarray(np.clip(output * 255.0, 0.0, 255.0).astype(np.uint8), mode="RGB")
    strength = f"factor={factor:.3f};gamma={gamma:.3f};highlight_q={threshold:.3f};preserve={preserve:.3f}"
    return TransformResult(result, "mixed_exposure_low_light", strength)


def _jpeg_roundtrip(image: Image.Image, quality: int) -> Image.Image:
    buffer = io.BytesIO()
    image.save(buffer, format="JPEG", quality=quality, subsampling=2, optimize=False)
    buffer.seek(0)
    with Image.open(buffer) as decoded:
        return decoded.convert("RGB").copy()


def apply_condition(
    base: Image.Image,
    label: str,
    rng: np.random.Generator,
) -> TransformResult:
    if label == "normal":
        # Normal includes ordinary, non-destructive JPEG saving so the model
        # does not treat every moderate JPEG artifact as "overcompressed".
        if rng.random() < 0.65:
            quality = int(rng.integers(80, 101))
            return TransformResult(_jpeg_roundtrip(base, quality), "mild_jpeg", f"quality={quality}")
        return TransformResult(base.copy(), "none", "none")

    if label == "blurred":
        choice = rng.random()
        if choice < 0.40:
            radius = float(rng.uniform(1.3, 4.2))
            result = base.filter(ImageFilter.GaussianBlur(radius=radius))
            return TransformResult(result, "gaussian_blur", f"radius={radius:.2f}")
        if choice < 0.70:
            length = int(rng.integers(7, 18)) | 1
            horizontal = bool(rng.integers(0, 2))
            result = _motion_blur(base, length, horizontal)
            axis = "horizontal" if horizontal else "diagonal"
            return TransformResult(result, "motion_blur", f"length={length};axis={axis}")
        return apply_camera_shake(base, rng)

    if label == "noisy":
        array = np.asarray(base, dtype=np.float32)
        sigma = float(rng.uniform(12.0, 35.0))
        gaussian = rng.normal(0.0, sigma, size=array.shape)
        # A small intensity-dependent component is closer to phone-camera noise
        # than fixed Gaussian noise alone.
        shot = rng.normal(0.0, np.sqrt(np.maximum(array, 1.0)) * 0.45)
        noisy = np.clip(array + gaussian + shot, 0.0, 255.0).astype(np.uint8)
        return TransformResult(Image.fromarray(noisy, mode="RGB"), "sensor_like_noise", f"sigma={sigma:.2f}")

    if label == "low_light":
        factor = float(rng.uniform(0.22, 0.55))
        gamma = float(rng.uniform(1.15, 1.65))
        array = np.asarray(base, dtype=np.float32) / 255.0
        dark = np.power(array, gamma) * factor
        if rng.random() < 0.35:
            sigma = float(rng.uniform(2.0, 7.0)) / 255.0
            dark += rng.normal(0.0, sigma, size=dark.shape)
        output = np.clip(dark * 255.0, 0.0, 255.0).astype(np.uint8)
        return TransformResult(Image.fromarray(output, mode="RGB"), "gamma_low_light", f"factor={factor:.3f};gamma={gamma:.3f}")

    if label == "overcompressed":
        quality = int(rng.integers(18, 51))
        result = _jpeg_roundtrip(base, quality)
        passes = 1
        if rng.random() < 0.35:
            second_quality = int(rng.integers(max(12, quality - 8), quality + 1))
            result = _jpeg_roundtrip(result, second_quality)
            passes = 2
        return TransformResult(result, "jpeg_roundtrip", f"quality={quality};passes={passes}")

    if label == "low_contrast":
        factor = float(rng.uniform(0.28, 0.65))
        # PIL adjusts around the image mean, so average luminance is largely
        # preserved and this class is less likely to collapse into low-light.
        result = ImageEnhance.Contrast(base).enhance(factor)
        return TransformResult(result, "contrast", f"factor={factor:.3f}")

    raise ValueError(f"Unsupported label: {label}")
