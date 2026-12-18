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
                vivid = red > 1.7 * green and red > 1.4 * blue
                hazy = red > green + 9 and blue > green + 4 and red >= blue - 4
                if red > 40 and (vivid or hazy):
                    positions.append(column)
                    break
        if not positions:
            raise ValueError(f"No red marker in {path}")
        leading = statistics.median(positions)
        left = max(0, round(leading) - 5)
        right = min(image.width, round(leading) + 6)
        centers = []
        for row in range(image.height // 5, image.height * 3 // 8, 3):
            colors = [image.getpixel((column, row))[:3] for column in range(left, right)]
            chroma = [red - (green + blue) / 2 for red, green, blue in colors]
            rise = [max(0, after - before) for before, after in zip(chroma, chroma[1:])]
            if sum(rise) > 9:
                centers.append(sum((left + offset + 0.5) * weight for offset, weight in enumerate(rise)) / sum(rise))
        return leading, statistics.median(centers) if centers else None


def capture(directory, label, *, identities_only=False):
    with (directory / 'flow.csv').open() as source:
        trace = list(csv.reader(source))
    images = sorted(directory.glob(f'{label}-*-*.png'))
    keys = [tuple(path.stem.split('-')[-2:]) for path in images]
    records = [(row[2], row[1]) for row in trace]
    matches = [index for index in range(len(records)) if records[index:index + len(keys)] == keys]
    if len(images) < 3 or not matches or len(matches) != 1 and not identities_only:
        raise ValueError('Expected a unique contiguous run of swaps')
    return images, trace[matches[0]:matches[0] + len(images)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('label')
    args = parser.parse_args()
    images, trace = capture(args.directory, args.label)
    samples = [edge(path) for path in images]
    for offset, (leading, center) in enumerate(samples):
        row = trace[offset]
        elapsed = (int(row[0]) - int(trace[0][0])) / 1e6
        detail = f', gradient center {center:.2f}' if center is not None else ''
        print(f'{row[2]} {row[1]:10s} at {elapsed:5.2f} ms: {leading} px{detail}, phase {row[4]}')
    leading, centers = zip(*samples)
    positions = leading if None in centers else centers
    real = [index for index, row in enumerate(trace) if row[1] == 'REAL']
    intervals = [(left, right) for left, right in zip(real, real[1:]) if right > left + 1]
    if not intervals or not all(positions[index] > positions[index + 1]
                                for left, right in intervals for index in range(left, right)):
        raise ValueError('No bracketed intermediate movement or nonmonotonic edge')


if __name__ == '__main__':
    main()
