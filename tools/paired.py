"""Prepare an integrated / legacy / legacy / integrated replay for one disposable JVM."""

import argparse
import shutil
from pathlib import Path


def prepare(directory, candidate, baseline):
    directory = directory.resolve()
    directory.mkdir(parents=True)
    for name, pack in [('AuramBliss', candidate), ('baseline', baseline)]:
        shutil.make_archive(str(directory / name), 'zip', pack, 'shaders')
    scene = Path(__file__).with_name('landmark.txt').read_text().split('wait 57')[0].splitlines()
    replay = ['focus', 'vsync true', 'cap 60', 'fov 85', 'sweep 20 0 0']
    for index, pack in enumerate(('AuramBliss', 'baseline', 'baseline', 'AuramBliss')):
        if index in (1, 3):
            scene.append(f'shader-variant {directory / pack}.zip')
        snapshot = 'snapshot pack=AuramBliss.zip dimension=minecraft:overworld iris=true light=positive'
        scene.extend(['wait 6', snapshot, 'wait 38'])
        replay.append('after ' + snapshot)
        for enabled in ('true', 'false') if index % 2 == 0 else ('false', 'true'):
            replay.extend(['open', f'enabled={enabled}', 'target=120', 'export=true', 'apply', 'close',
                           'pan 0 45 -30', 'wait 8', 'sweep 20 0 0'])
    replay.extend(['sweep 0 0 0', 'blur'])
    (directory / 'paired.txt').write_text('\n'.join(scene) + '\n')
    (directory / 'paired.replay').write_text('\n'.join(replay) + '\n')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('candidate', type=Path)
    parser.add_argument('baseline', type=Path)
    args = parser.parse_args()
    prepare(args.directory, args.candidate, args.baseline)
