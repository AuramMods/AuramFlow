"""Score all exactly paired display, zero-shutter, pre-finish and native samples."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image


def read(filename):
    with Image.open(filename) as image:
        return np.asarray(image.convert('RGB'), dtype=np.int16)


def score(root, case, blur, parity):
    results = sorted(root.glob(f'spanab{case}-*-result.png'))
    assert len(results) >= 8, (case, len(results))
    differences = []
    for result in results:
        prefix = result.name.removesuffix('result.png')
        final = read(result)
        native, scene, control = [read(root / (prefix + layer + '.png')) for layer in ('native', 'input', 'control')]
        height, width = final.shape[:2]
        crop = np.s_[height // 8:height * 3 // 8, width // 8:width * 7 // 8]
        shutter = abs(final - control)
        differences.append((shutter.mean(), (shutter > 2).mean(), abs(control[crop] - scene[crop]).mean(),
                            abs(final[crop] - native[crop]).mean(), np.percentile(abs(final[crop] - native[crop]), 99)))
    mean, changed, finish, native, tail = np.mean(differences, axis=0)
    print(f'{case} n={len(results)} effect={mean:.4f} >2={changed:.3%} finish={finish:.3f} native={native:.3f} p99={tail:.2f}')
    if case.startswith('fx'):
        assert mean > .1, case
        if case != 'fxmixed':
            assert native <= 1.1 and tail <= 4, case
    elif not blur:
        assert mean == 0, case
    elif case in ('pan', 'real'):
        assert mean > .005, case
    if case == 'off' and parity:
        assert native <= 1.1 and tail <= 4, case


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('--no-blur', action='store_true')
    parser.add_argument('--motion-only', action='store_true')
    parser.add_argument('--effects', action='store_true')
    parser.add_argument('--scale', action='store_true')
    args = parser.parse_args()
    cases = ['fxwet', 'fxexit', 'fxdamage', 'fxhurt', 'fxmixed'] if args.effects else ['pan', 'still', 'real', 'off']
    if args.scale:
        cases = ['travel', 'off']
    for label in cases:
        score(args.directory, label, not args.no_blur, not args.motion_only)
