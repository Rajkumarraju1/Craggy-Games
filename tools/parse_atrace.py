"""Summarize an `atrace --async_dump` text capture.

Pairs B/E trace markers per thread, sums slice durations per label, and
prints the busiest sections - used to find what the UI thread does during
scroll/fling in the Craggy Games home screen.

Usage: python tools/parse_atrace.py <trace.txt> [thread-name-substring]
"""
import re
import sys
from collections import defaultdict

path = sys.argv[1]
needle = sys.argv[2] if len(sys.argv) > 2 else None

LINE = re.compile(
    r"^(?P<comm>.{1,20})-(?P<tid>\d+)\s+\(\s*(?P<pid>\d+)\)|"
    r"^(?P<comm2>.{1,20})-(?P<tid2>\d+)"
)

# atrace text lines look like:
# craggygames-5337  ( 5337) [004] .... 12345.678901: tracing_mark_write: B|5337|section
PAT = re.compile(
    r"^(?P<comm>.+?)-(?P<tid>\d+)\s+\(\s*(?P<pid>\d+)\s*\)\s+\[[0-9 ]+\]\s+"
    r".*?\s(?P<ts>\d+\.\d+):\s+tracing_mark_write:\s+(?P<kind>[BESCI])\|(?P<pid2>\d+)\|?(?P<rest>.*)$"
)

events = []
comm_by_tid = {}
with open(path, encoding="utf-8", errors="replace") as f:
    for line in f:
        m = PAT.match(line)
        if not m:
            continue
        tid = int(m["tid"])
        comm_by_tid.setdefault(tid, m["comm"].strip())
        kind = m["kind"]
        ts = float(m["ts"])
        if kind == "B":
            events.append((tid, ts, "B", m["rest"].strip()))
        elif kind == "E":
            events.append((tid, ts, "E", ""))
        elif kind in ("S", "C"):
            pass

events.sort(key=lambda e: (e[0], e[1]))

# Optionally restrict to threads whose name contains the needle (e.g. the
# app's main thread, whose comm is the truncated process name).
if needle:
    matching = {t for t, c in comm_by_tid.items() if needle.lower() in c.lower()}
    events = [e for e in events if e[0] in matching]
    tid_events = defaultdict(int)
    for tid, _, _, _ in events:
        tid_events[tid] += 1

total = defaultdict(float)   # label -> summed ms
count = defaultdict(int)     # label -> count
maxd = defaultdict(float)    # label -> max ms
tid_events = defaultdict(int)

for tid, ts, kind, label in events:
    tid_events[tid] += 1

# pick the thread with the most events (that is the UI thread here)
ui_tid = max(tid_events, key=tid_events.get) if tid_events else None
print(f"threads: {len(tid_events)}, busiest tid={ui_tid} ({comm_by_tid.get(ui_tid, '?')}), "
      f"events={tid_events.get(ui_tid, 0)}")

stack = []  # list of (label, start_ts)
for tid, ts, kind, label in events:
    if tid != ui_tid:
        continue
    if kind == "B":
        stack.append((label, ts))
    elif kind == "E" and stack:
        lab, start = stack.pop()
        d = (ts - start) * 1000.0
        total[lab] += d
        count[lab] += 1
        maxd[lab] = max(maxd[lab], d)

rows = sorted(total.items(), key=lambda kv: -kv[1])
print(f"{'total ms':>10} {'count':>7} {'avg ms':>8} {'max ms':>8}  section")
for lab, t in rows[:30]:
    print(f"{t:10.1f} {count[lab]:7} {t / count[lab]:8.2f} {maxd[lab]:8.2f}  {lab[:90]}")
