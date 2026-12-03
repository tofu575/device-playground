"""Summarize completed measurement rows by scenario, mode, device pair and direction."""
import csv
from collections import defaultdict
import math
from statistics import median
import sys


def summarize(rows):
    """Count attempts and misses; calculate nearest-rank p95 over detected packets."""
    groups = defaultdict(lambda: {"hit": [], "miss": 0, "invalid": 0})
    trials = set()
    for row in rows:
        key = tuple(row[field].strip() for field in
                    ("scenario", "service_mode", "device_pair", "direction"))
        trial = row["trial"].strip()
        if not all((*key, trial)) or (*key, trial) in trials:
            raise ValueError("missing condition or duplicate trial and direction")
        trials.add((*key, trial))
        result = groups[key]
        outcome = row["outcome"].strip()
        if outcome == "hit":
            value = int(row["latency_ms"])
            if value < 0 or int(row["packet_count"]) < 1:
                raise ValueError("a hit needs a nonnegative latency and observed packet")
            result["hit"].append(value)
        elif outcome in {"miss", "invalid"}:
            if row["latency_ms"].strip() or not row["reason"].strip():
                raise ValueError("a miss or invalid trial needs a reason and empty latency")
            result[outcome] += 1
        else:
            raise ValueError(f"unknown outcome: {outcome}")
    for key, result in sorted(groups.items()):
        hits = sorted(result["hit"])
        count = len(hits) + result["miss"]
        yield (*key, count, len(hits), result["miss"], result["invalid"],
               f"{len(hits) / count:.1%}" if count else "",
               median(hits) if hits else "", hits[math.ceil(len(hits) * .95) - 1] if hits else "")


if __name__ == "__main__":
    with open(sys.argv[1], newline="", encoding="utf-8-sig") as source:
        writer = csv.writer(sys.stdout)
        writer.writerow(["scenario", "service_mode", "device_pair", "direction", "valid",
                         "hit", "miss", "invalid", "detection_rate", "median_ms", "p95_ms"])
        writer.writerows(summarize(csv.DictReader(source)))
