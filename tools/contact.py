"""Compare independent layers without crossing a real-source handoff."""

import argparse
from itertools import groupby
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageOps


def pair(directory, label, bounds):
    paths = sorted(directory.glob(f'{label}-*-*.png'), key=lambda path: int(path.stem.split('-')[-3]))
    groups = groupby(paths, key=lambda path: path.stem.split('-')[-2])
    frames = max((list(group) for _, group in groups), key=len, default=[])
    if len(frames) < 2:
        raise ValueError(f'Need two captures with the same source for {directory}/{label}')
    print(label, frames[0].name, frames[-1].name)
    crops = []
    for path in (frames[0], frames[-1]):
        with Image.open(path) as image:
            crops.append(image.convert('RGB').crop(bounds))
    change = ImageChops.difference(*crops).point(lambda channel: min(255, 6 * channel))
    return crops[0], crops[1], change


def sheet(hands, crossing, snow):
    rows = [('Cow', crossing, 'spanoff', 'spancow', (855, 392, 1105, 562)),
            ('Sword', hands, 'spanheld', 'spanstrike', (1250, 353, 1700, 659)),
            ('Smoke', crossing, 'spanoff', 'spancow2', (406, 103, 656, 273)),
            ('Rain', crossing, 'spanrainoff', 'spanrain2', (50, 202, 300, 372))]
    if snow:
        rows.append(('Snow', snow, 'spansnowoff', 'spansnow', (780, 100, 1030, 270)))
    output = Image.new('RGB', (1304, 38 + 144 * len(rows)), '#19212c')
    draw = ImageDraw.Draw(output)
    for index, caption in enumerate(('OFF   first', 'last', 'change x6', 'ON   first', 'last', 'change x6')):
        draw.text((72 + 202 * index + 14 * (index // 3), 12), caption, fill='white')
    for row, (name, game, off, on, crop) in enumerate(rows):
        top = 34 + row * 144
        draw.text((10, top + 62), name, fill='white')
        for index, image in enumerate(pair(game, off, crop) + pair(game, on, crop)):
            output.paste(ImageOps.contain(image, (200, 136)), (72 + 202 * index + 14 * (index // 3), top))
    return output


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('hands', type=Path)
    parser.add_argument('crossing', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--snow', type=Path)
    args = parser.parse_args()
    sheet(args.hands, args.crossing, args.snow).save(args.output, lossless=True)
