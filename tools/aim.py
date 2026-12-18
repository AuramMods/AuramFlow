"""Correlate QA mouse turns with the first feasible production aim sample and handoff."""

import argparse
import json
import re
from pathlib import Path

import numpy as np
from PIL import Image


def summarize(root):
    game = root / 'minecraft'
    rows = sorted([row for file in (game / 'logs').glob('auramflow-*.json')
                   for row in json.loads(file.read_text())['swaps'] if row.get('motion')], key=lambda row: row['returnNanos'])
    logs = (root / 'console.log').read_text(errors='replace')
    events = re.findall(r'FLOW_FLICK start=(\d+) yaw=(\S+) to=(\S+) processed=(\d+) correction=(\w+) label=(\w+)', logs)
    if not events or not rows:
        raise ValueError('Need a diagnostic recording spanning the processed flick commands')
    for start, initial, final, processed, enabled, label in events:
        window = [row for row in rows if 0 <= row['motion']['sampledNanos'] - int(start) < 195_000_000]
        if not window:
            print(label, 'outside recording')
            continue
        aim = next((row['motion']['inputNanos'] for row in window if row['motion']['inputNanos'] >= int(start)), int(processed))
        feasible = [row for row in window if row['motion']['sampledNanos'] >= aim]
        moved = [row for row in feasible if abs(row['motion']['sourceYaw'] + row['motion']['appliedYaw'] - float(initial)) > 1]
        first = (moved[0]['returnNanos'] - aim) / 1e6 if moved else None
        handoff = next((row for row in feasible if row['motion']['viewNanos'] >= aim), None)
        print(f'{label} late={enabled}, first feasible={bool(moved and moved[0] == feasible[0])}, '
              f'first movement ms={first}, new source={handoff["source"] if handoff else "outside window"}')
        if moved:
            rest = feasible[feasible.index(moved[0]):]
            error = max(abs(row['motion']['sourceYaw'] + row['motion']['appliedYaw'] - float(final)) for row in rest)
            print(f'  peak error after first response over {len(rest)} swaps: {error:.3f} deg')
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
