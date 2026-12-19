"""Compare time-based FlowReplay pans. Window swaps are not physical scanout."""

import argparse
import csv
import json
import re
from collections import Counter
from itertools import groupby
from pathlib import Path

from timeline import Swap, stats


def percentiles(values):
    return stats([value for value in values if value > 0])


def section(swaps, diagnostics, hz, real_only):
    pairs = list(zip(swaps, swaps[1:]))
    intervals = [right.nanos - left.nanos for left, right in pairs]
    if not intervals or min(intervals) <= 0:
        raise ValueError('Missing or out-of-order swap timestamps')
    seconds = sum(intervals) / 1e9
    counts = Counter(right.delivery(left) for left, right in pairs)
    gaps = sum(max(0, int(delta * hz / 1e9 + .5) - 1) for delta in intervals)
    slots = max(len(intervals) + gaps, round(seconds * hz))
    useful = (len(intervals) - counts['REPEAT']) / slots
    first, last = swaps[0].source, swaps[-1].source
    fresh = [right for left, right in pairs if left.source != right.source]
    strides = (right.source - left.source for left, right in pairs if left.source != right.source)
    alternating = max((len(list(run)) for stride, run in groupby(strides) if stride == 2), default=0)
    deliveries = ' / '.join(f'{counts[kind]/seconds:.1f}' for kind in ('GENERATED', 'REAL', 'REPEAT'))
    age = percentiles([row.nanos - row.submitted for row in fresh])
    source_age = percentiles([row.nanos - row.submitted for row in swaps[1:]])
    print(f'{first}..{last} {seconds:.2f}s n={len(intervals)} rate={len(intervals)/seconds:.1f} '
          f'G/R/H={deliveries} source={(last-first)/seconds:.1f} skipped={last-first-len(fresh)} '
          f'longestStride2={alternating} useful={useful:.1%} gaps={gaps} interval={stats(intervals)} first={age} age={source_age}')
    rows = [row for row in diagnostics if first <= row['source'] <= last and row['target'] == (0 if real_only else hz)]
    if len(rows) < 2:
        return
    print(f"  recorded n={len(rows)} light={sum(row['tier']=='LIGHT' for row in rows)/len(rows):.1%} "
          f"failures={rows[-1]['failures']-rows[0]['failures']} dropped={rows[-1]['drops']-rows[0]['drops']}")
    first_use = [row for prior, row in zip(rows, rows[1:])
                 if row['source'] != prior['source'] and row['renderToSwapUs'] > 0]
    print('   render-to-first=' + stats([row['renderToSwapUs'] * 1000 for row in first_use]),
          'render-to-submit=' + stats([(row['renderToSwapUs'] - row['ageUs']) * 1000 for row in first_use]))
    samples = [row['timing'] for row in rows if row.get('timing')]
    poses = [row for row in rows if row.get('motion') and row['motion'].get('sampleNanos')]
    if poses:
        print('   pose-to-return=' + stats([row['returnNanos'] - row['motion']['sampleNanos'] for row in poses]),
              'behind-source=' + stats([row['motion']['viewNanos'] - row['motion']['sampleNanos'] for row in poses]),
              'draw-cpu=' + stats([sample['drawEndNanos'] - sample['startNanos'] for sample in samples]))
    if samples:
        print('  ', ' '.join(f'{key}={samples[-1][key]-samples[0][key]}'
                            for key in ('missed', 'notReady', 'discarded')))
        print('  ', ' '.join(f'{key}={percentiles([sample[key] for sample in samples])}'
                            for key in ('pairGpuNanos', 'drawGpuNanos', 'blitGpuNanos', 'parkedNanos')))
        captures = {row['source']: row['timing'] for row in rows if row.get('timing')}
        print('  ', ' '.join(f'{key}={percentiles([sample[key] for sample in captures.values()])}'
                            for key in ('copyCpuNanos', 'copyGpuNanos')),
              'swap=' + stats([row['returnNanos'] - row['timing']['swapNanos'] for row in rows if row.get('timing')]))


def evaluate(root):
    game = root / 'minecraft'
    log = (root / 'console.log').read_text(errors='replace')
    commands = re.findall(r'FLOW_OK (.*?) tier=(\w+) .*?state=(.*?) id=(\d+)', log)
    if not any(command.startswith('pan ') for command, *_ in commands) or 'FLOW_FAIL' in log:
        raise ValueError(f'Check replay commands in {root}')
    with (game / 'flow.csv').open() as trace:
        swaps = [Swap(int(time), kind, int(source), int(submitted), float(phase), int(started))
                 for time, kind, source, submitted, phase, started in csv.reader(trace)]
    diagnostics = [row for file in sorted((game / 'logs').glob('auramflow-*.json'))
                   for row in json.loads(file.read_text())['swaps']]
    hz = 120
    print(root.name)
    for (command, tier, state, start), (*_, stop) in zip(commands, commands[1:]):
        if command.startswith('target='):
            hz = int(command.split('=')[1])
        if not command.startswith('pan '):
            continue
        rows = [row for row in swaps if int(start) < row.source < int(stop)]
        if not rows:
            raise ValueError(f'No samples in {root} for {command} at {start}')
        active = re.search(r'(?:Interpolate|Rotation) (\d+)', state)
        target = int(active[1]) if active else hz
        print(f"{command} → {target} {'real-only' if tier == 'OFF' else 'Flow'}", end=' ')
        section([row for row in rows if row.nanos >= rows[0].nanos + 500_000_000], diagnostics, target, tier == 'OFF')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('runs', type=Path, nargs='+')
    for directory in parser.parse_args().runs:
        evaluate(directory)
