"""Fit FTB terrain rotation in consecutive back-buffer captures; inspect fixed HUD ink separately."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

from landmark import capture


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
    paths, trace = capture(args.directory, args.label)
    images = [np.asarray(Image.open(path).convert('RGB').crop(bounds), dtype=float) for path in paths]
    steps = []
    for index in range(1, len(images)):
        angle, residual, unchanged = fit(images[index - 1], images[index], radius)
        elapsed = (int(trace[index][0]) - int(trace[index - 1][0])) / 1e6
        handoff = trace[index][2] != trace[index - 1][2]
        print(paths[index].name, f'{angle:+.3f}° in {elapsed:.2f}ms handoff={handoff} fit={residual} static={unchanged}')
        steps.append(angle)
    print(f'intervals={len(steps)} held={np.count_nonzero(np.abs(steps) < .01)} '
          f'reversed={np.count_nonzero(np.array(steps) * np.sum(steps) < 0)}')
    if not any(abs(step) >= .01 for step in steps):
        raise ValueError('No measurable map rotation')


if __name__ == '__main__':
    main()
