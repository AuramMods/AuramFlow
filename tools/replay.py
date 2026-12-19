"""Drive FlowReplay in a fresh disposable AuramBliss QA runner directory."""

import argparse
import time
from pathlib import Path


def await_message(log, marker, timeout):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        for line in log:
            if 'FLOW_FAIL' in line or 'QA_FAIL' in line:
                raise RuntimeError(line.strip())
            if marker in line:
                print(line.strip(), flush=True)
                return
        time.sleep(.15)
    raise TimeoutError(marker)


def replay(root, script):
    path = root / 'minecraft' / 'flow-command'
    with (root / 'console.log').open(errors='replace') as log:
        await_message(log, 'joined the game', 760)
        time.sleep(15)
        for command in script.read_text().splitlines():
            if command.startswith('after '):
                await_message(log, 'QA_COMMAND ' + command[6:], 90)
                continue
            if command.startswith('wait '):
                time.sleep(float(command.split()[1]))
                continue
            pending = path.with_suffix('.new')
            pending.write_text(command)
            pending.replace(path)
            await_message(log, f'FLOW_OK {command} tier=', 45)
            time.sleep(.65)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('script', type=Path)
    args = parser.parse_args()
    replay(args.root, args.script)
