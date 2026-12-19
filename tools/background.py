"""Check Dynamic FPS transitions and actual pillar motion in background.replay."""

import argparse
import csv
import json
import re
from pathlib import Path

from landmark import capture, edge


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    root = parser.parse_args().root
    game = root / 'minecraft'
    states = json.loads((game / 'config/dynamic_fps.json').read_text())['states']
    log = (root / 'console.log').read_text(errors='replace')
    events = re.findall(r'FLOW_WINDOW (\w+) now=(\d+) previous=(\d+) FPS \(\d+r\+(\d+)g\)', log)
    if [event[0] for event in events] != ['focus', 'leave', 'blur', 'minimize', 'restore', 'enter', 'focus', 'leave']:
        raise ValueError('Expected a complete background.replay run')
    with (game / 'flow.csv').open() as trace:
        swaps = [(int(row[0]), row[1]) for row in csv.reader(trace)]

    paths, frames = capture(game, 'spanbackground')
    positions = [edge(path)[0] for path in paths]
    print('Pillar edge (px):', positions)
    if len(paths) != 10 or any(left <= right for left, right in zip(positions, positions[1:])):
        raise ValueError('Repeated or reversed background image')
    if not int(events[2][1]) < int(frames[0][0]) < int(frames[-1][0]) < int(events[3][1]):
        raise ValueError('Capture outside the unfocused interval')

    for index, state in enumerate(['unfocused', 'invisible', 'unfocused', 'hovered', 'focused'], start=2):
        start = int(events[index][1]) + 500_000_000
        _, end, total, generated = events[index + 1]
        kinds = [kind for time, kind in swaps if start <= time < int(end)]
        rate = len(kinds) * 1e9 / (int(end) - start)
        print(f'{state}: {rate:.1f} swaps/s, HUD {total} FPS including {generated} generated')
        if state == 'focused':
            if not int(generated) or 'GENERATED' not in kinds:
                raise ValueError('Generation did not resume')
            continue
        target = states.get(state, {}).get('frame_rate_target', 0)
        if int(generated) or any(kind != 'REAL' for kind in kinds):
            raise ValueError(f'Unexpected generation or holds while {state}')
        if max(abs(rate - target), abs(int(total) - target)) > target * .25:
            raise ValueError(f'Expected {target} real FPS while {state}')


if __name__ == '__main__':
    main()
