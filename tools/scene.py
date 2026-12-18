"""Count visible changes in every adjacent stationary-camera crop of a FlowReplay span."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

from landmark import capture


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('label')
    parser.add_argument('--held', action='store_true', help='expect locked pixels between real sources')
    parser.add_argument('--crop', type=int, nargs=4, required=True, metavar=('LEFT', 'TOP', 'RIGHT', 'BOTTOM'))
    args = parser.parse_args()
    paths, trace = capture(args.directory, args.label, identities_only=True)
    images = []
    for path in paths:
        with Image.open(path) as image:
            images.append(np.asarray(image.crop(args.crop).convert('RGB'), dtype=np.float32))
    changed = np.count_nonzero(np.max(abs(np.diff(images, axis=0)), axis=3) >= 8, axis=(1, 2))
    same = np.array([first[2] == second[2] for first, second in zip(trace, trace[1:])])
    for name, mask in [('within', same), ('handoff', ~same)]:
        counts = changed[mask]
        print(f'{name}: {np.count_nonzero(counts >= 6)}/{len(counts)} moving intervals, pixels={counts.tolist()}')
    if not same.any():
        raise ValueError('Need adjacent outputs from one source')
    if args.held == bool(np.any(changed[same] >= 6)):
        raise ValueError('Unexpected stationary-camera motion result')


if __name__ == '__main__':
    main()
