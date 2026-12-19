"""Read AuramFlow's in-game capture. Times are CPU swap returns, not scanout."""

import argparse
import json
from collections import Counter
from pathlib import Path

from timeline import stats


def report(path, start, end):
    data = json.loads(path.read_text())
    rows = [row for row in data["swaps"] if start <= row["elapsedUs"] / 1e6 < end]
    if len(rows) < 2:
        raise ValueError(f"{path}: fewer than two completed swaps in interval")
    first, last = rows[0], rows[-1]
    seconds = (last["elapsedUs"] - first["elapsedUs"]) / 1e6
    counts = Counter(row["kind"] for row in rows[1:])
    paths = Counter((row["path"], row["tier"], row["target"]) for row in rows[1:])
    config = data["settings"]
    print(f"{path.name}: {data['device']} {data['driver']} {data['width']}x{data['height']} "
          f"refresh={first['refresh']} cap={data['cap']} vsync={data['vsync']} "
          f"{config.get('mode', 'interpolation' if config.get('enabled') else 'off')}")
    actual = [row for previous, row in zip(rows, rows[1:]) if previous['source'] != row['source']]
    real = len(actual) / seconds
    generated = sum(previous['source'] == row['source'] and row['kind'] == 'GENERATED'
                    for previous, row in zip(rows, rows[1:])) / seconds
    print(f"{seconds:.2f}s IDs {first['source']}..{last['source']}: {real+generated:.1f} FPS "
          f"({real:.1f}r+{generated:.1f}g), {(last['produced']-first['produced'])/seconds:.1f} produced/s, "
          + ", ".join(f"{last[key]-first[key]} {key}" for key in ('drops', 'late', 'failures')))
    print("Raw swap paths:", dict(counts))
    print("p50/95/99 ms: interval", stats([row['intervalUs'] * 1000 for row in rows[1:]]),
          "real render-to-swap", stats([row['renderToSwapUs'] * 1000 for row in actual if row['renderToSwapUs'] >= 0]),
          "real submit-to-swap", stats([row['ageUs'] * 1000 for row in actual]),
          "last GPU sample (per swap)", stats([row['lastGpuUs'] * 1000 for row in rows[1:] if row['lastGpuUs'] > 0]))
    print("Swaps:", ", ".join(f"{name} {tier} {target}: {count}" for (name, tier, target), count in paths.most_common()))
    timed = [(left, row, row['timing']) for left, row in zip(rows, rows[1:])
             if row.get('timing') and 'sampleNanos' in (row.get('motion') or {})
             and 'returnNanos' in left and 'returnNanos' in row]
    if timed:
        print('Presenter p50/95/99 ms: return to draw',
              stats([timing['startNanos'] - left['returnNanos'] for left, _, timing in timed]),
              'draw submission', stats([timing['drawEndNanos'] - timing['startNanos'] for _, _, timing in timed]),
              'before swap', stats([timing['swapNanos'] - timing['drawEndNanos'] for _, _, timing in timed]),
              'swap', stats([row['returnNanos'] - timing['swapNanos'] for _, row, timing in timed]),
              'pose age', stats([row['returnNanos'] - row['motion']['sampleNanos'] for _, row, _ in timed]))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", type=Path, nargs="+")
    parser.add_argument("--start", type=float, default=0, help="seconds from capture start")
    parser.add_argument("--end", type=float, default=10, help="exclusive end in seconds")
    arguments = parser.parse_args()
    for source in arguments.files:
        report(source, arguments.start, arguments.end)
