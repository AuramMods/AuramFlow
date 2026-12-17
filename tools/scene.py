"""Check stationary world interpolation in a HUD-free crop of a FlowReplay span."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

from landmark import capture


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('label')
    parser.add_argument('--crop', type=int, nargs=4, required=True, metavar=('LEFT', 'TOP', 'RIGHT', 'BOTTOM'))
    args = parser.parse_args()
    paths, trace = capture(args.directory, args.label)
    images = []
    for path in paths:
        with Image.open(path) as image:
            images.append(np.asarray(image.crop(args.crop).convert('RGB'), dtype=np.float32))
    real = [index for index, row in enumerate(trace) if row[1] == 'REAL']
    checked = 0
    for start, end in zip(real, real[1:]):
        if end == start + 1:
            continue
        delta = images[end] - images[start]
        mask = np.max(np.abs(delta), axis=2) >= 10
        if mask.sum() < 6:
            raise ValueError('Not enough changing world pixels in the requested crop')
        direction = delta[mask]
        energy = (direction ** 2).sum()
        previous = 0
        for index in range(start + 1, end):
            row = trace[index]
            if row[1] != 'GENERATED' or row[2] != trace[end][2] or float(row[4]) >= 0:
                raise ValueError('Expected interpolated swaps between real endpoints')
            progress = ((images[index] - images[start])[mask] * direction).sum() / energy
            print(paths[index].name, f'{mask.sum()} changed pixels; measured {progress:.3f}, requested {1 + float(row[4]):.3f}')
            if not previous < progress < 1:
                raise ValueError('Duplicate or non-intermediate world pixels')
            previous = progress
            checked += 1
    if not checked:
        raise ValueError('Need a real/generated/real bracket')


if __name__ == '__main__':
    main()
