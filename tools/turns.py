"""Score each adjacent pair in a FlowReplay spin, including changes of source."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image


def landmark(path, fov, pitch, last):
    with Image.open(path) as image:
        width, height = image.size
        rows = np.asarray(image)[round(height * .38):round(height * .465), :, :3]
    red, green, blue = rows.transpose(2, 0, 1)
    concrete = (blue > 1.45 * red) & (blue > 1.45 * green) & (blue > 60)
    columns = np.flatnonzero(concrete.mean(axis=0) > .5)
    regions = np.split(columns, np.flatnonzero(np.diff(columns) > 1) + 1)
    edges = [int(region[-1]) + 1 for region in regions if len(region) >= 12 and region[-1] < width * .58]
    if not edges:
        return None
    focal = height * .5 / np.tan(np.deg2rad(fov) / 2)
    tilt = np.deg2rad(pitch)
    depth = focal * np.cos(tilt) + height * .0775 * np.sin(tilt)
    edge = edges[-1] if last is None else min(edges, key=lambda column: abs(column - last[0]))
    bearing = np.rad2deg(np.arctan2(edge - width / 2, depth))
    return edge, bearing, depth, width


def run(paths, args):
    last = None
    errors = []
    for path in paths:
        marker = landmark(path, args.fov, args.pitch, last)
        source = path.stem.split('-')[-2]
        if last and marker:
            column, bearing, depth, width = last
            expected = width / 2 + np.tan(np.deg2rad(bearing - args.step)) * depth
            if 0 < expected < width * .58:
                error = abs(marker[0] - expected) / max(1, abs(column - expected))
                errors.append(error)
                print(f'{prior}->{source}: {column}->{marker[0]} px, expected {expected:.1f}, '
                      f'{bearing-marker[1]:.2f} deg, projected step error {error:.1%}')
        prior, last = source, marker
    print(f'{len(errors)}/{len(paths)-1} intervals with the blue edge in the tracking region', end='')
    if errors:
        print(f', p95 error {np.percentile(errors, 95):.1%}')
    else:
        print()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('labels', nargs='+')
    parser.add_argument('--step', type=float, default=50 / 6, help='nominal degrees per display slot')
    parser.add_argument('--fov', type=float, default=110)
    parser.add_argument('--pitch', type=float, default=5)
    args = parser.parse_args()
    for label in args.labels:
        paths = sorted(args.directory.glob(f'{label}-*-*.png'), key=lambda path: int(path.stem.split('-')[-3]))
        if len(paths) < 2:
            parser.error(f'No image sequence for {label}')
        print(label)
        run(paths, args)
