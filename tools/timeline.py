"""Summarize FlowReplay swap traces, without inferring panel scanout."""

import argparse
import csv
from collections import Counter
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Swap:
    nanos: int
    kind: str
    source: int
    submitted: int
    phase: float
    started: int

    def delivery(self, previous):
        if self.source != previous.source:
            return 'REAL'
        return 'GENERATED' if self.kind == 'GENERATED' else 'REPEAT'


def stats(samples):
    if not samples:
        return "n/a"
    samples.sort()
    return "/".join(f"{samples[round((len(samples)-1)*quantile)] / 1e6:.2f}" for quantile in (.5, .95, .99))


def report(swaps):
    if len(swaps) < 2:
        raise ValueError("Need two or more completed swaps")
    duration = (swaps[-1].nanos - swaps[0].nanos) / 1e9
    pairs = list(zip(swaps, swaps[1:]))
    counts = Counter(right.delivery(left) for left, right in pairs)
    intervals = [right.nanos - left.nanos for left, right in pairs]
    drops = sum(max(0, right.source - left.source - 1) for left, right in pairs)
    fresh = [right for left, right in pairs if right.source != left.source]
    duplicates = sum(right.kind != 'REPEAT' and left.source == right.source and left.phase == right.phase for left, right in pairs)
    print(f"{duration:.2f}s, source IDs {swaps[0].source}..{swaps[-1].source}, "
          f"{sum(counts.values()) / duration:.1f} swaps/s, {(counts['REAL'] + counts['GENERATED']) / duration:.1f} FPS: "
          f"{counts['GENERATED'] / duration:.1f}G / {counts['REAL'] / duration:.1f}R, "
          f"{counts['REPEAT'] / duration:.1f}H, {len(fresh)/duration:.1f} new sources/s, {drops} missing IDs, {duplicates} duplicate phases")
    print(f"p50/95/99 ms: intervals {stats(intervals)}, "
          f"submit-to-first-use {stats([row.nanos - row.submitted for row in fresh])}, "
          f"generated source age {stats([row.nanos - row.submitted for prior, row in pairs if row.delivery(prior) == 'GENERATED'])}")
    if duplicates or min(intervals) <= 0:
        raise ValueError("Inspect repeated phases or nonmonotonic timestamps")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path)
    parser.add_argument("--first", type=int, default=0)
    parser.add_argument("--last", type=int)
    parser.add_argument("--tail", type=float, help="last N seconds of the selected range")
    parser.add_argument("--motion", action="store_true", help="first through last generated frame in range")
    args = parser.parse_args()
    with args.csv.open() as trace:
        swaps = [Swap(int(time), kind, int(source), int(submitted), float(phase), int(started))
                 for time, kind, source, submitted, phase, started in csv.reader(trace)
                 if int(source) >= args.first and (args.last is None or int(source) <= args.last)]
    if args.tail and swaps:
        swaps = [row for row in swaps if swaps[-1].nanos - row.nanos <= args.tail * 1e9]
    if args.motion:
        indices = [index for index, row in enumerate(swaps) if row.kind == "GENERATED"]
        if not indices:
            parser.error("no generated frames in range")
        swaps = swaps[indices[0]:indices[-1]+1]
    report(swaps)


if __name__ == "__main__":
    main()
