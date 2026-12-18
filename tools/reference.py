"""Grade all withheld production-warp outputs, without using panel timing as truth."""

import argparse
import csv
import json
from collections import defaultdict
from pathlib import Path

import numpy as np
from PIL import Image


def landmarks(image, heading):
    height, width = image.shape[:2]
    focal = height / 2 / np.tan(np.deg2rad(55))
    blue = image[int(height * .82), :, 2].astype(float)
    edges = np.flatnonzero((blue[:-1] > 159) & (blue[1:] <= 159))
    positions = edges + .5 + (blue[edges] - 159) / (blue[edges] - blue[edges + 1])
    result = {}
    for identity in range(int(heading // 40) - 2, int(heading // 40) + 3):
        angle = identity * 40 + 12 - heading
        if abs(angle) > 46:
            continue
        expected = width / 2 + focal * np.tan(np.deg2rad(angle))
        nearest = min(positions, key=lambda edge: abs(edge - expected), default=np.nan)
        result[identity] = (expected, nearest if abs(expected - nearest) < focal * .36 else np.nan)
    return result


def distribution(values):
    return dict(count=len(values), **{label: round(float(val), 5) for label, val in
                zip(('p50', 'p95', 'p99', 'max'), np.percentile(values, [50, 95, 99, 100]))})


def covered(identity, row):
    landmark = identity * 40 + 12
    target_angle = np.deg2rad(landmark - float(row['trueYaw']))
    for key in ('sourceYaw', 'priorYaw'):
        if key in row:
            source_angle = np.deg2rad(landmark - float(row[key]))
            if abs(source_angle) < np.deg2rad(66) and .32 * np.cos(target_angle) < .49 * np.cos(source_angle):
                return True
    return False


def grade(file):
    with file.open() as stream:
        rows = list(csv.DictReader(stream))
    height, width = int(rows[0]['height']), int(rows[0]['width'])
    stats = defaultdict(list)
    report = dict(slots=len(rows), withheld=0, eligible=0, uncovered=0, missed=0, reversed=0, repeated=0)
    for row in rows:
        for metric in ('pairNs', 'drawNs'):
            if int(row[metric]) > 0:
                stats[metric].append(int(row[metric]))
    path = file.with_suffix('.rgba')
    if not path.stat().st_size:
        return {key: distribution(values) for key, values in stats.items()}
    frames = np.memmap(path, mode='r', dtype='uint8', shape=(len(rows), 3, height, width, 4))
    previous = {}
    worst = (-1, 0)
    for index, (row, frame) in enumerate(zip(rows, frames)):
        actual, latest, truth = frame
        heading = float(row['trueYaw'])
        current = landmarks(actual, heading)
        for identity in previous.keys() & current.keys():
            expected = current[identity][0] - previous[identity][0]
            if abs(expected) < .75:
                continue
            report['eligible'] += 1
            observed = current[identity][1] - previous[identity][1]
            if not covered(identity, row) or not covered(identity, rows[index - 1]):
                report['uncovered'] += 1
                if np.isfinite(observed):
                    stats['uncoveredStep'].append(abs(observed / expected - 1))
                continue
            if not np.isfinite(observed):
                report['missed'] += 1
                continue
            report['reversed'] += int(observed * np.sign(expected) < -.2)
            report['repeated'] += int(abs(observed) <= .2)
            error = abs(observed / expected - 1)
            stats['step'].append(error)
            if row['source'] != rows[index - 1]['source']:
                stats['handoff'].append(error)
        previous = current
        if not int(row['withheld']):
            continue
        report['withheld'] += 1
        stats['pose'].append(abs(heading - float(row['actualYaw'])))
        stats['bufferMs'].append((int(row['deadline']) - int(row['sample'])) / 1e6)
        delta = np.abs(actual[:, :, :3].astype(np.int16) - truth[:, :, :3]).mean(axis=2) / 255
        stats['mae'].append(delta.mean())
        labels, source = truth[:, :, 3], latest[:, :, 3]
        edge = (labels != np.roll(labels, 1, 0)) | (labels != np.roll(labels, 1, 1))
        for name, region in [('boundary', edge), ('exposed', (labels == 1) & (source != 1)),
                             ('hud', labels == 10), ('portal', (labels == 9) | (source == 9))]:
            if region.any():
                stats[name].append(delta[region].mean())
        red, green, blue = actual[:, :, :3].transpose(2, 0, 1)
        score = delta.mean()
        for name, kind, visible in [('entity', 4, (red > 154) & (green < 115) & (blue < 100)),
                                    ('hand', 8, (red > 150) & (green > 135) & (blue < 110)),
                                    ('weather', 7, (red < 110) & (green > 148) & (blue > 145))]:
            target = labels == kind
            union = (visible | target).sum()
            if union:
                loss = (visible ^ target).sum() / union
                stats[name + 'Loss'].append(loss)
                stats[name + 'Trail'].append((visible & ~target).sum() / union)
                score += loss
        worst = max(worst, (score, index))
    report['worst'] = worst[1]
    strip = np.concatenate([frames[worst[1], part, ::-1, :, :3] for part in (1, 0, 2)], axis=1)
    Image.fromarray(strip).save(file.with_suffix('.png'))
    return {**report, **{key: distribution(values) for key, values in stats.items()}}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directories', nargs='+', type=Path)
    args = parser.parse_args()
    for directory in args.directories:
        results = {file.stem: grade(file) for file in sorted(directory.glob('*-*.csv'))}
        if not results:
            parser.error(f'No reference traces in {directory}')
        (directory / 'scores.json').write_text(json.dumps(results, indent=2) + '\n')
        for label, result in results.items():
            print(directory.name, label, ' '.join(f'{key}={value["p95"]:.4f}' if isinstance(value, dict)
                  else f'{key}={value}' for key, value in result.items() if key not in ('pairNs', 'drawNs', 'bufferMs')))
