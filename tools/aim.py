"""Check whether a controlled flick moves before a real camera sample or beyond it."""

import argparse
import json
import re
from pathlib import Path

import numpy as np
from PIL import Image


def delta(start, end):
    return (end - start + 180) % 360 - 180


def camera(row):
    return row['motion']['sourceYaw'] + row['motion']['appliedYaw']


def summarize(root):
    game = root / 'minecraft'
    rows = sorted([row for file in (game / 'logs').glob('auramflow-*.json')
                   for row in json.loads(file.read_text())['swaps'] if row.get('motion')], key=lambda row: row['returnNanos'])
    logs = (root / 'console.log').read_text(errors='replace')
    events = re.findall(r'FLOW_FLICK start=(\d+) yaw=(\S+) to=(\S+) processed=(\d+)(?: correction=\w+)? label=(\w+)', logs)
    if not events or not rows:
        raise ValueError('Need a diagnostic recording spanning the processed flick commands')
    for start, initial, final, processed, label in events:
        window = [row for row in rows if 0 <= row['motion']['sampledNanos'] - int(start) < 350_000_000]
        if not window:
            print(label, 'outside recording')
            continue
        origin = next((camera(row) for row in reversed(rows) if row['motion']['sampledNanos'] < int(start)), float(initial))
        direction = np.sign(delta(float(initial), float(final)))
        positions = [delta(origin, camera(row)) * direction for row in window]
        sources = [0, *(delta(origin, row['motion']['sourceYaw']) * direction for row in window)]
        first = next(((row['returnNanos'] - int(processed)) / 1e6
                      for row, angle in zip(window, positions) if angle > .1), None)
        early = sum(abs(angle) > .1 for row, angle in zip(window, positions)
                    if row['motion']['viewNanos'] < int(start))
        overshoot = max(0, max(positions) - max(sources), min(sources) - min(positions))
        steps = np.diff([0, *positions])
        reversals = sum(step < -.1 for step in steps)
        print(f'{label} first movement ms={first}, before source={early}, overshoot={overshoot:.3f} deg, '
              f'reversals={reversals}, largest step={max(abs(steps)):.3f} deg, '
              f'final player-camera error={abs(delta(float(final), camera(window[-1]))):.3f} deg')
        images = sorted(game.glob(f'{label}-*.png'))
        still = sorted(game.glob('anyhold-*.png'))
        if images and still:
            with Image.open(still[-1]) as frozen:
                reference = np.asarray(frozen, dtype=float)
            diffs = []
            for path in images:
                with Image.open(path) as image:
                    diffs.append(round(float(np.abs(np.asarray(image) - reference).mean()), 2))
            print('  mean absolute RGB delta from frozen source', diffs)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    summarize(parser.parse_args().root)
