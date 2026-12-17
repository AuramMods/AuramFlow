"""Track the leading red pillar edge in a right-turn FlowReplay capture."""

import argparse
import csv
import statistics
from pathlib import Path

from PIL import Image


def edge(path):
    with Image.open(path) as image:
        positions = []
        for row in range(image.height // 5, image.height * 3 // 8, 3):
            for column in range(image.width):
                red, green, blue = image.getpixel((column, row))[:3]
                if red > 1.7 * green and red > 1.4 * blue and red > 40:
                    positions.append(column)
                    break
    if not positions:
        raise ValueError(f"No red marker in {path}")
    return statistics.median(positions)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('label')
    args = parser.parse_args()
    with (args.directory / 'flow.csv').open() as source:
        trace = list(csv.reader(source))
    images = sorted(args.directory.glob(f'{args.label}-*-*.png'))
    keys = [tuple(path.stem.split('-')[-2:]) for path in images]
    records = [(row[2], row[1]) for row in trace]
    matches = [index for index in range(len(records)) if records[index:index + len(keys)] == keys]
    if len(images) < 3 or len(matches) != 1:
        raise ValueError('Expected a unique contiguous run of swaps')
    start = matches[0]
    positions = [edge(path) for path in images]
    for offset, position in enumerate(positions):
        row = trace[start + offset]
        elapsed = (int(row[0]) - int(trace[start][0])) / 1e6
        print(f'{row[2]} {row[1]:10s} at {elapsed:5.2f} ms: {position} px, phase {row[4]}')
    real = [index for index, (_, kind) in enumerate(keys) if kind == 'REAL']
    intervals = [(left, right) for left, right in zip(real, real[1:]) if right > left + 1]
    if not intervals or not all(positions[index] > positions[index + 1]
                                for left, right in intervals for index in range(left, right)):
        raise ValueError('No bracketed intermediate movement or nonmonotonic edge')


if __name__ == '__main__':
    main()
