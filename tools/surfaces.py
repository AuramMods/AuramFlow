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
    real = [index for index, row in enumerate(trace) if row[1] == 'REAL']
    for start, end in zip(real, real[1:]):
        if end - start < 3 or any(row[1] != 'GENERATED' for row in trace[start + 1:end]):
            continue
        centers = np.array(positions[start:end + 1])
        travel = centers[-1] - centers[0]
        if abs(travel) < 1:
            continue
        if args.held:
            if all(abs(positions[index] - (centers[0] if trace[index][2] == trace[start][2] else centers[-1])) < .1
                   for index in range(start + 1, end)):
                return
        else:
            progress = (centers - centers[0]) / travel
            if np.all(np.diff(progress) > 0):
                return
    raise ValueError('No matching real / generated / real motion bracket. Check visibility, swing timing and switches.')


if __name__ == '__main__':
    main()
