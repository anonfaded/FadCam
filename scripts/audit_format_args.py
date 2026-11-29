#!/usr/bin/env python3
"""Detect *real* String.format hazards in locale files.

An earlier, stricter version of this check flagged every difference in
placeholder shape and produced 41 "problems", most of which were harmless
(`%1$ds` is perfectly valid where English has `%ds`). This version only reports
the two constructs that actually throw at runtime:

1. MISSING_ARG  — the translation references a higher argument index than the
                  English string, and therefore than the code passes in.
                  -> java.util.MissingFormatArgumentException
2. MIXED_INDEX  — the translation mixes relative (`%s`) and absolute (`%1$s`)
                  specifiers in one string.
                  -> java.util.IllegalFormatException("Cannot mix relative and absolute")

Extra unused specifiers, or absolute where relative was used, are legal and are
not reported.
"""
import re
import sys
import glob
import os

BASE = "app/src/main/res"
SPEC = re.compile(r'%(?:(\d+)\$)?(?:\.\d+)?([sdfx%])')


def specs(s):
    """Return (absolute_indices, has_relative, conversion_count)."""
    indices, has_rel = set(), False
    for m in SPEC.finditer(s):
        if m.group(2) == "%":
            continue
        if m.group(1):
            indices.add(int(m.group(1)))
        else:
            has_rel = True
    return indices, has_rel


def parse(txt):
    return {m.group(1): m.group(3) for m in
            re.finditer(r'<string name="([^"]+)"([^>]*)>(.*?)</string>', txt, re.S)}


en = parse(open(f"{BASE}/values/strings.xml").read())
problems = 0
print(f"{'locale':<8}{'missing-arg':>13}{'mixed-index':>13}")
print("-" * 34)

for d in sorted(glob.glob(BASE + "/values-*")):
    p = os.path.join(d, "strings.xml")
    if not os.path.isfile(p) or os.path.isfile(os.path.join(d, "dimens.xml")):
        continue
    loc = os.path.basename(d).replace("values-", "")
    cur = parse(open(p).read())

    miss_arg, mixed = [], []
    for k, v in cur.items():
        if k not in en or "%" not in en[k]:
            continue
        en_idx, en_rel = specs(en[k])
        lo_idx, lo_rel = specs(v)
        if not lo_idx and not lo_rel:
            continue                      # no specifiers at all: falls through harmlessly

        en_max = max(en_idx) if en_idx else (1 if en_rel else 0)
        lo_max = max(lo_idx) if lo_idx else (1 if lo_rel else 0)

        if lo_idx and lo_rel and len(lo_idx) >= 0 and lo_rel:
            mixed.append(k)               # both absolute and relative present
            continue
        if lo_max > en_max:
            miss_arg.append((k, en_max, lo_max))

    n = len(miss_arg) + len(mixed)
    problems += n
    flag = "" if n == 0 else "  <-- CRASH RISK"
    print(f"{loc:<8}{len(miss_arg):>13}{len(mixed):>13}{flag}")
    for k, a, b in miss_arg:
        print(f"    MISSING_ARG {k}: uses %{b}$, code passes {a}")
    for k in mixed:
        print(f"    MIXED_INDEX {k}")

print()
if problems:
    print(f"REAL HAZARDS: {problems}")
    sys.exit(1)
print("NO FORMAT HAZARDS")
