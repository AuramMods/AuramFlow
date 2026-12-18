"""Compare saved Minecraft screenshots with independent pre-swap FlowReplay captures."""

import argparse
from pathlib import Path

from PIL import Image, ImageChops


def verify(game, name):
    with Image.open(game / 'screenshots' / f'{name}.png') as shot:
        rgb = shot.convert('RGB')
    for capture in sorted(game.glob(f'any{name}-*.png')):
        with Image.open(capture) as frame:
            if frame.size == rgb.size and not ImageChops.difference(rgb, frame.convert('RGB')).getbbox():
                print(f'{name}: exact match {capture.name}')
                return
    raise ValueError(f'No matching window frame for {name}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('game', type=Path)
    parser.add_argument('names', nargs='+')
    args = parser.parse_args()
    for label in args.names:
        verify(args.game, label)
