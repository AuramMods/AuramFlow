"""Measure shadow drift over a flat receiver in the north-facing shadow replay."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

from landmark import capture


def sample(path):
    with Image.open(path) as image:
        scale = image.height / 480
        center = image.width / 2
        crop = (center - 175 * scale, 148 * scale, center + 175 * scale, 226 * scale)
        red, _, blue = np.moveaxis(np.asarray(image.crop(crop).convert('RGB'), dtype=float), 2, 0)
    mask = (red < 164) & (blue > red + 6)
    head = mask[:round(15 * scale)]
    columns = np.nonzero(head)[1]
    arm = np.nonzero(mask[round(54 * scale):])[1]
    if len(columns) < head.size * .05 or len(arm) == 0:
        raise ValueError(f'No clear player shadow in {path}')
    return (columns.mean() + crop[0]) / scale, len(columns) / len(head) / scale, np.percentile(arm, 99) / scale


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('labels', nargs='+')
    args = parser.parse_args()
    for label in args.labels:
        paths, trace = capture(args.directory, label, identities_only=True)
        centers, widths, reach = np.array([sample(path) for path in paths]).T
        handoff = [left[2] != right[2] for left, right in zip(trace, trace[1:])]
        jumps = np.abs(np.diff(centers))[handoff]
        print(f'{label}: range={np.ptp(centers):.2f}px width={np.median(widths):.2f}px '
              f'armRange={np.ptp(reach):.2f}px handoffs={jumps.round(2).tolist()} centers={centers.round(1).tolist()}')


if __name__ == '__main__':
    main()
