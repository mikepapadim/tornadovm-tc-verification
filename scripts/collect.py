#!/usr/bin/env python3
"""Recompute every count the report quotes from a pinned TornadoVM checkout.

Usage: collect.py <tornadovm-checkout> <git-rev> [<out-dir>]
Reads files with `git show <rev>:<path>` so the working tree's state does not matter.
"""
import csv, re, subprocess, sys, collections, pathlib

repo, rev = sys.argv[1], sys.argv[2]
out = pathlib.Path(sys.argv[3] if len(sys.argv) > 3 else "data")
out.mkdir(parents=True, exist_ok=True)

def git(*a):
    return subprocess.run(["git", "-C", repo, *a], check=True, capture_output=True, text=True).stdout

files = git("ls-tree", "-r", "--name-only", rev).splitlines()
def show(p):
    return git("show", f"{rev}:{p}")

def write(name, header, rows):
    with open(out / name, "w", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(header)
        w.writerows(rows)

TC = "tornado-compiler/"

# 1. error codes: registered in ErrorCodes.java
ec = next(p for p in files if p.endswith("tc-ir/src/main/java/uk/ac/manchester/tornado/tc/ir/ErrorCodes.java"))
src = show(ec)
codes = re.findall(r'"(TC-[EW]\d{4})",\s*new Entry\(Category\.([A-Z_]+)', src)
if not codes:
    codes = [(c, "?") for c in sorted(set(re.findall(r'"(TC-[EW]\d{4})"', src)))]
seen = {}
for c, cat in codes:
    seen.setdefault(c, cat)
ranges = {"1": "frontend", "2": "ir/parser/verifier", "3": "lowering", "4": "target", "9": "internal"}
write("error_codes.csv", ["code", "kind", "range", "category"],
      [(c, "warning" if c[3] == "W" else "error", ranges.get(c[4], "?"), cat) for c, cat in sorted(seen.items())])

# raised in main sources?
main_java = [p for p in files if p.startswith(TC) or "drivers-common" in p]
main_java = [p for p in main_java if p.endswith(".java") and "/src/main/" in p and not p.endswith("ErrorCodes.java")]
raised = collections.Counter()
for p in main_java:
    for c in re.findall(r'TC-[EW]\d{4}', show(p)):
        raised[c] += 1
write("error_codes_raised.csv", ["code", "mentions_in_main_sources"], [(c, raised.get(c, 0)) for c in sorted(seen)])

# 2. lit tests per module/area
lit = [p for p in files if p.startswith(TC) and "/src/test/lit/" in p and p.endswith(".tcir") and "/Inputs/" not in p]
rows = collections.Counter()
checks = collections.Counter()
for p in lit:
    mod = p.split("/")[1]
    area = p.split("/src/test/lit/")[1].split("/")[0]
    rows[(mod, area)] += 1
    checks[(mod, area)] += len(re.findall(r'^\s*;\s*CHECK', show(p), re.M))
write("lit_tests.csv", ["module", "area", "files", "check_lines"], [(m, a, n, checks[(m, a)]) for (m, a), n in sorted(rows.items())])

# 3. JUnit test methods per module
junit = collections.Counter()
for p in files:
    if p.startswith(TC) and "/src/test/java/" in p and p.endswith(".java"):
        junit[p.split("/")[1]] += len(re.findall(r'@(?:Test|ParameterizedTest)\b', show(p)))
write("junit_tests.csv", ["module", "test_methods"], sorted(junit.items()))

# 4. verifier codes with an expected-error lit test
ver = [p for p in lit if "/Verifier/" in p]
covered = set()
for p in ver:
    covered |= set(re.findall(r'TC-E21\d\d', show(p)))
vcodes = sorted(c for c in seen if c.startswith("TC-E21"))
write("verifier_coverage.csv", ["code", "has_expected_error_lit"], [(c, c in covered) for c in vcodes])

# 5. TC unittests and whether tornado-test registers them
tt = show("tornado-assembly/src/bin/tornado-test")
uts = [p for p in files if p.startswith("tornado-unittests/src/main/java/") and "/unittests/tc/" in p and p.endswith(".java")]
write("tc_unittests.csv", ["class", "tests", "registered_in_tornado_test"],
      [(pathlib.Path(p).stem, len(re.findall(r'@Test\b', show(p))), pathlib.Path(p).stem in tt) for p in sorted(uts)])

# 6. CI workflows: which mention which checks
wf = [p for p in files if p.startswith(".github/workflows/")]
keys = ["test-nogpu", "fast-tests", "tornado-test", "selftest", "tornado-fuzz", "divergence", "tc.verify", "checkstyle"]
write("ci_checks.csv", ["workflow", *keys], [(pathlib.Path(p).name, *[k in show(p) for k in keys]) for p in sorted(wf)])

print(f"rev {git('rev-parse', '--short', rev).strip()}: {len(seen)} codes, {len(lit)} lit files, {sum(junit.values())} junit tests")
