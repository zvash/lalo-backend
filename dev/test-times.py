"""Summarize Failsafe timings without printing test output."""

import re
import xml.etree.ElementTree as ET
from pathlib import Path

STARTED = re.compile(r"\bStarted [\w.$]+ in (\d+(?:\.\d+)?) seconds")


def timings(path):
    suite = ET.parse(path).getroot()
    starts = [
        float(seconds)
        for output in suite.iter("system-out")
        for seconds in STARTED.findall(output.text or "")
    ]
    return suite.attrib["name"].split(".")[-1], float(suite.attrib["time"]), starts


def main():
    rows = [timings(path) for path in sorted(Path("target/failsafe-reports").glob("TEST-*.xml"))]
    if not rows:
        raise SystemExit("No Failsafe reports found. Run make verify first.")

    total = sum(time for _, time, _ in rows)
    starts = [seconds for _, _, times in rows for seconds in times]
    print(f"{len(rows)} classes, {total:.1f} s tests, {len(starts)} contexts in {sum(starts):.1f} s")
    print(f"{'Class':<40} {'Tests (s)':>10} {'Contexts':>9} {'Start (s)':>10}")
    for name, time, times in sorted(rows, key=lambda row: sum(row[2]), reverse=True)[:20]:
        print(f"{name:<40} {time:10.1f} {len(times):9} {sum(times):10.1f}")


if __name__ == "__main__":
    main()
