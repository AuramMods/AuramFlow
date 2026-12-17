"""Fit FTB terrain rotation in consecutive back-buffer captures; inspect fixed HUD ink separately."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image


def fit(base, image, radius):
    rows, cols = np.indices(base.shape[:2]) - radius
    inside = (np.hypot(rows, cols) < radius * .87) & (np.hypot(rows, cols) > radius * .14)
    mask = inside & ((cols + rows) % 4 == 0)
    row, col = rows[mask], cols[mask]
    reference = image[mask]

    def error(degrees):
        angle = np.radians(degrees)
        left = radius + col * np.cos(angle) - row * np.sin(angle)
        top = radius + col * np.sin(angle) + row * np.cos(angle)
        start = left.astype(int)
        line = top.astype(int)
        weight = (left - start)[:, None]
        blend = (top - line)[:, None]
        upper = base[line, start] * (1 - weight) + base[line, start + 1] * weight
        lower = base[line + 1, start] * (1 - weight) + base[line + 1, start + 1] * weight
        return np.abs(reference - (upper * (1 - blend) + lower * blend)).mean()

    coarse = min(np.arange(-12, 12.1, .5), key=error)
    best = min(np.arange(coarse - .45, coarse + .46, .05), key=error)
    row, col = rows[inside], cols[inside]
    reference = image[inside]
    best = min(np.arange(best - .075, best + .076, .005), key=error)
    return round(float(best), 3), round(float(error(best)), 3), round(float(error(0)), 3)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('label')
    parser.add_argument('center', type=int, nargs=2)
    parser.add_argument('radius', type=int)
    args = parser.parse_args()
    left, top = args.center
    radius = args.radius
    bounds = left - radius, top - radius, left + radius, top + radius
    paths = sorted(args.directory.glob(f'{args.label}-*-*.png'))
    images = [np.asarray(Image.open(path).convert('RGB').crop(bounds), dtype=float) for path in paths]
    found = False
    for index in range(len(images) - 2):
        if 'REAL' not in paths[index].name or 'GENERATED' not in paths[index + 1].name:
            continue
        final = next((end for end in range(index + 2, len(images)) if 'REAL' in paths[end].name), None)
        if final is None:
            continue
        angles = [0.0]
        for end in range(index + 1, final + 1):
            angle, residual, unchanged = fit(images[index], images[end], radius)
            print(paths[end].name, f'{angle}°, fit error {residual}, no-motion error {unchanged}')
            angles.append(angle)
        if not all(np.diff(angles) * angles[-1] > 0):
            raise ValueError(f'Inspect non-intermediate angles: {angles}')
        found = True
    if not found:
        raise ValueError('No real/generated/real bracket')


if __name__ == '__main__':
    main()
