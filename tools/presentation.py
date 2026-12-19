"""Install a probe in a disposable pack or verify its pre-swap captures."""

import argparse
import json
import shutil
from pathlib import Path

import numpy as np
from PIL import Image


def fixture(shader, destination, broken):
    shutil.copytree(shader, destination)
    fragment = destination / 'shaders/lib/auram_present.glsl'
    text = fragment.read_text().replace('vec3 auramPresentV1(', 'vec3 unmarked(')
    fragment.write_text(text + '''
vec3 auramPresentV1(vec2 point) {
    vec3 scene = unmarked(point);
    float stripe = mod(floor(gl_FragCoord.x), 2.0);
    if (abs(scene.b - .875) < .003 && abs(abs(scene.g - .5) - .25) < .003) return vec3(0.);
    return vec3(stripe, flowPhase < 0. ? .75 : .25, .875);
}
''' + ('invalid_glsl;\n' if broken else ''))


def verify(game, fallback):
    traces = [row for log in sorted((game / 'logs').glob('auramflow-*.json'))
              for row in json.loads(log.read_text())['swaps']]
    assert traces and all(left['returnNanos'] < right['returnNanos'] for left, right in zip(traces, traces[1:]))
    direct = [row for row in traces if row['path'] == 'Disabled']
    assert direct and all(row['kind'] == 'REAL' and not row.get('timing') and not row.get('motion') for row in direct)
    if fallback:
        assert all(not row.get('finish') and row['kind'] != 'GENERATED' for row in traces)
    else:
        revisions = {row.get('finish') for row in traces}
        assert len(revisions) == 1 and None not in revisions, revisions
        assert {row['kind'] for row in traces} == {'GENERATED', 'REAL', 'REPEAT'}
    for label in ['spancold', 'spanpan', 'spanoff', 'spanback']:
        files = sorted(game.glob(f'{label}-*.png'))
        assert len(files) == 10, label
        real_only = label in ['spancold', 'spanoff']
        phases = set()
        for filename in files:
            image = np.asarray(Image.open(filename).convert('RGB'), dtype=np.int16)
            stripe = np.arange(image.shape[1]) % 2 * 255
            match = (abs(image[:, :, 0] - stripe) <= 1) & (abs(image[:, :, 2] - 223) <= 1)
            if fallback:
                assert match.mean() < .01, filename
                assert image[image.shape[0] // 3:2 * image.shape[0] // 3].std() > 5, filename
                continue
            green = image[:, :, 1]
            phase = max((64, 191), key=lambda value: (match & (abs(green - value) <= 1)).sum())
            assert (match & (abs(green - phase) <= 1)).mean() > .60, filename
            height, width = green.shape
            row = image[height * 3 // 16]
            for amount, foreground, column in [(0., [0, 255, 0], 10), (.5, [128, 0, 0], 5), (.25, [64, 128, 0], 7)]:
                for pixel in range(width * column // 16, width * column // 16 + 4):
                    expected = np.array([stripe[pixel], phase, 223]) * amount + foreground
                    assert abs(row[pixel] - expected).max() <= 3, (filename, pixel, row[pixel], expected)
            phases.add(phase)
            if real_only:
                assert filename.stem.endswith('-REAL') and phase == 64, filename
        if not real_only and not fallback:
            assert 191 in phases and any('GENERATED' in name.stem for name in files), label
        print(label, len(files), sorted(phases))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('--copy-from', type=Path)
    parser.add_argument('--fallback', action='store_true')
    args = parser.parse_args()
    if args.copy_from:
        fixture(args.copy_from, args.directory, args.fallback)
    else:
        verify(args.directory, args.fallback)
