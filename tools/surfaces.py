"""Measure the diamond blade or the red pillar seen through the linked Optics portal."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

from landmark import capture


def position(path, marker):
    with Image.open(path) as image:
        width, height = image.size
        bounds = (.28, .31, .70, .40) if marker == 'portal' else (.38, .38, 1, 1)
        left, top, right, bottom = (round(value * size) for value, size in zip(bounds, (width, height, width, height)))
        crop = image.crop((left, top, right, bottom)).convert('RGB')
        red, green, blue = np.asarray(crop, dtype=np.float32).transpose(2, 0, 1)
    if marker == 'portal':
        weight = np.maximum(red - np.maximum(green, blue) - 18, 0)
    else:
        weight = np.maximum(np.minimum(green, blue) - red - 30, 0) * (green > .9 * blue)
    if np.count_nonzero(weight) < 50:
        raise ValueError(f'{marker} outside the fixture crop in {path.name}')
    return left + np.average(np.arange(right - left), weights=weight.sum(axis=0))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('marker', choices=('portal', 'blade'))
    parser.add_argument('label')
    parser.add_argument('--held', action='store_true', help='expect frozen pixels with the motion switch off')
    args = parser.parse_args()
    paths, trace = capture(args.directory, args.label)
    positions = [position(path, args.marker) for path in paths]
    for row, center in zip(trace, positions):
        print(f'{row[2]} {row[1]:10s} phase {float(row[4]):6.3f} center {center:.2f} px')
    same = np.array([first[2] == second[2] for first, second in zip(trace, trace[1:])])
    steps = np.diff(positions)
    elapsed = np.diff([int(row[0]) for row in trace]) / 1e6
    speed = steps / elapsed
    for label, mask in [('within', same), ('handoff', ~same)]:
        travel = abs(steps[mask])
        if not len(travel):
            print(f'{label} intervals=0')
            continue
        print(f'{label} intervals={len(travel)} held={(travel < .1).sum()} '
              f'median={np.median(travel):.2f}px max={max(travel):.2f}px '
              f'p95 speed={np.percentile(abs(speed[mask]), 95):.2f}px/ms')
    changes = np.flatnonzero(~same) + 1
    reversals = np.count_nonzero((steps[:-1] * steps[1:] < 0) & (abs(steps[:-1]) > .1) & (abs(steps[1:]) > .1))
    print(f'brackets={max(0, len(changes) - 1)} direction changes={reversals}')
    if not same.any():
        raise ValueError('No adjacent outputs from the same source')
    if args.held and np.any(abs(steps[same]) >= .1):
        raise ValueError('Expected a locked layer within each real source')
    if not args.held and np.all(abs(steps[same]) < .1):
        raise ValueError('No independent motion in this sample')


if __name__ == '__main__':
    main()
