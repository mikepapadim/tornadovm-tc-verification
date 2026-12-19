#!/usr/bin/env python3
"""Build every figure from data/*.csv and data/curated/*.csv.

Usage: make_figures.py [data-dir] [out-dir]
Writes <name>.svg (light) and <name>-dark.svg for each figure.
"""
import csv
import pathlib
import sys

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.colors import ListedColormap  # noqa: E402

DATA = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "data")
OUT = pathlib.Path(sys.argv[2] if len(sys.argv) > 2 else "figures")
OUT.mkdir(parents=True, exist_ok=True)

# Colour-blind-safe (Okabe-Ito based) roles.
THEMES = {
    "light": dict(bg="#ffffff", fg="#1f2328", muted="#6e7781", grid="#d0d7de",
                  strong="#0072B2", medium="#56B4E9", weak="#E69F00", none="#eaeef2", bad="#D55E00", good="#009E73"),
    "dark": dict(bg="#0d1117", fg="#e6edf3", muted="#8b949e", grid="#30363d",
                 strong="#4ea8de", medium="#2b6f99", weak="#e0a030", none="#21262d", bad="#ff7b54", good="#3fb950"),
}


def rows(name):
    with open(DATA / name) as f:
        return list(csv.DictReader(f))


def style(ax, t):
    ax.set_facecolor(t["bg"])
    for s in ax.spines.values():
        s.set_color(t["grid"])
    ax.tick_params(colors=t["fg"], labelsize=9)
    ax.title.set_color(t["fg"])
    ax.xaxis.label.set_color(t["fg"])
    ax.yaxis.label.set_color(t["fg"])


def save(fig, name, theme):
    suffix = "" if theme == "light" else "-dark"
    fig.savefig(OUT / f"{name}{suffix}.svg", facecolor=fig.get_facecolor(), bbox_inches="tight")
    plt.close(fig)


def matrix(name, title, row_labels, col_labels, cells, levels, legend, theme, width=10, cell_text=None):
    t = THEMES[theme]
    colours = [t[l] for l in levels]
    index = {l: i for i, l in enumerate(levels)}
    grid = [[index[c] for c in r] for r in cells]
    fig, ax = plt.subplots(figsize=(width, 0.42 * len(row_labels) + 1.6), facecolor=t["bg"])
    ax.imshow(grid, cmap=ListedColormap(colours), vmin=0, vmax=len(levels) - 1, aspect="auto")
    ax.set_xticks(range(len(col_labels)), col_labels, rotation=25, ha="right")
    ax.set_yticks(range(len(row_labels)), row_labels)
    ax.set_xticks([x - 0.5 for x in range(1, len(col_labels))], minor=True)
    ax.set_yticks([y - 0.5 for y in range(1, len(row_labels))], minor=True)
    ax.grid(which="minor", color=t["bg"], linewidth=2)
    ax.tick_params(which="minor", length=0)
    if cell_text:
        for y, r in enumerate(cell_text):
            for x, s in enumerate(r):
                if s:
                    on_strong = levels[grid[y][x]] in ("strong", "bad")
                    ax.text(x, y, s, ha="center", va="center", fontsize=7, color="#ffffff" if on_strong else t["fg"])
    style(ax, t)
    ax.set_title(title, loc="left", fontsize=11, pad=10, color=t["fg"])
    handles = [plt.Rectangle((0, 0), 1, 1, color=t[l]) for l in levels]
    leg = ax.legend(handles, legend, loc="upper left", bbox_to_anchor=(1.01, 1), frameon=False, fontsize=8)
    for txt in leg.get_texts():
        txt.set_color(t["fg"])
    save(fig, name, theme)


def coverage(theme):
    data = rows("curated/pipeline_coverage.csv")
    cols = ["structural", "legality", "semantic_interp", "jvm_differential", "device_tests", "formal"]
    labels = ["structural\nverifier", "target\nlegality", "semantic\n(interpreter)", "JVM\ndifferential", "device\ntests", "formal /\nexternal"]

    def level(v):
        if v.startswith("jit"):
            return "strong"
        if v in ("test", "ci-gpu", "test-each"):
            return "medium"
        if v == "none":
            return "none"
        return "weak"

    cells = [[level(r[c]) for c in cols] for r in data]
    text = [[("" if r[c] == "none" else r[c].replace("jit-end/test-each", "jit-end").replace("vercors/sentryward on PTX", "PTX tools")) for c in cols] for r in data]
    matrix("01-pipeline-coverage", "Where each kind of check runs, per pipeline stage", [r["stage"] for r in data], labels, cells,
           ["strong", "medium", "weak", "none"], ["every JIT compile", "tests / GPU CI", "manual / external", "nothing"], theme, width=11, cell_text=text)


def pass_reach(theme):
    data = rows("curated/pass_reach.csv")
    cols = ["pass_equivalence", "jvm_equivalence"]
    cells = [["good" if r[c] == "yes" else "none" for c in cols] for r in data]
    matrix("07-semantic-check-reach", "Which passes the semantic checks see", [r["pass"] for r in data], ["per-pass\nequivalence\n(TC-E9004)", "JVM vs\ninterpreter"],
           cells, ["good", "none"], ["checked", "not checked"], theme, width=6)


def conformance(theme):
    data = rows("conformance.csv")
    cases = list(dict.fromkeys(r["case"] for r in data))
    combos = [("CUDA RTX 4090", "default"), ("CUDA RTX 4090", "strict"), ("CUDA RTX 4090", "ub"),
              ("OpenCL RTX 4090", "default"), ("OpenCL RTX 4090", "strict"), ("OpenCL RTX 4090", "ub"),
              ("OpenCL Intel UHD 770", "default"), ("OpenCL Intel UHD 770", "strict"), ("OpenCL Intel UHD 770", "ub"),
              ("HIP Radeon AI PRO R9700", "default"), ("HIP Radeon AI PRO R9700", "strict"), ("HIP Radeon AI PRO R9700", "ub")]
    look = {(r["case"], r["device"], r["mode"]): r for r in data}
    cells, text = [], []
    for c in cases:
        row, trow = [], []
        for d, m in combos:
            r = look[(c, d, m)]
            if r["match"] == "true":
                row.append("good"); trow.append("")
            elif r["device_bits"].startswith("ERROR"):
                row.append("none"); trow.append("fp64")
            else:
                row.append("bad"); trow.append("x")
        cells.append(row); text.append(trow)
    labels = [f"{d.replace('OpenCL ', 'OCL ').replace(' RTX 4090', ' 4090').replace('Intel UHD 770', 'UHD').replace('HIP Radeon AI PRO R9700', 'HIP R9700')}\n{m}" for d, m in combos]
    matrix("03-jls-conformance", "JLS edge cases: device bits vs JVM bits (ub = signed C arithmetic, pre-TC)", cases, labels, cells,
           ["good", "bad", "none"], ["bit-identical", "differs", "refused (no fp64)"], theme, width=11, cell_text=text)


def conformance_bars(theme):
    t = THEMES[theme]
    data = rows("conformance.csv")
    devs = ["CUDA RTX 4090", "OpenCL RTX 4090", "OpenCL Intel UHD 770", "HIP Radeon AI PRO R9700"]
    modes = [("ub", "weak", "ub (signed C)"), ("default", "medium", "TC default"), ("strict", "strict", "TC strict")]
    total = len({r["case"] for r in data})
    fig, ax = plt.subplots(figsize=(8, 3.6), facecolor=t["bg"])
    w = 0.26
    for i, (m, colour, label) in enumerate(modes):
        ys = [sum(1 for r in data if r["device"] == d and r["mode"] == m and r["match"] == "true") for d in devs]
        bars = ax.bar([x + (i - 1) * w for x in range(len(devs))], ys, w, color=t[colour if colour != "strict" else "strong"], label=label)
        for b, y in zip(bars, ys):
            ax.text(b.get_x() + b.get_width() / 2, y + 0.2, str(y), ha="center", fontsize=8, color=t["fg"])
    ax.axhline(total, color=t["muted"], linestyle="--", linewidth=1)
    ax.text(len(devs) - 0.5, total + 0.25, f"{total} cases", ha="right", fontsize=8, color=t["muted"])
    ax.set_xticks(range(len(devs)), [d.replace("HIP Radeon AI PRO R9700", "HIP R9700") for d in devs])
    ax.set_ylim(0, total + 2)
    ax.set_ylabel("cases bit-identical to the JVM")
    ax.grid(axis="y", color=t["grid"], linewidth=0.5)
    ax.set_axisbelow(True)
    style(ax, t)
    ax.set_title("JLS edge-case conformance by mode", loc="left", fontsize=11, color=t["fg"])
    leg = ax.legend(frameon=False, fontsize=8, loc="lower right")
    for txt in leg.get_texts():
        txt.set_color(t["fg"])
    save(fig, "04-conformance-by-mode", theme)


def layers(theme):
    t = THEMES[theme]
    ec = rows("error_codes.csv")
    lit = rows("lit_tests.csv")
    junit = rows("junit_tests.csv")
    layers_ = [
        ("Refusal: error codes (TC-E/W)", len(ec), "codes"),
        ("Structural verifier rules (E21xx)", sum(1 for r in ec if r["code"].startswith("TC-E21")), "rules"),
        ("Lit tests (FileCheck)", len(lit) and sum(int(r["files"]) for r in lit), "files"),
        ("JUnit tests (no GPU)", sum(int(r["test_methods"]) for r in junit), "methods"),
        ("Per-pass equivalence corpus", 218, "functions"),
        ("JVM differential (unittests corpus)", 471, "kernels"),
        ("JLS edge-case probe", len({r['case'] for r in rows('conformance.csv')}), "cases x 3 devices x 3 modes"),
        ("Device unit tests (tornado-test)", 2446, "tests per device"),
        ("SentryWard static race check", 330, "kernels"),
    ]
    fig, ax = plt.subplots(figsize=(9, 4.2), facecolor=t["bg"])
    names = [l[0] for l in layers_][::-1]
    vals = [l[1] for l in layers_][::-1]
    units = [l[2] for l in layers_][::-1]
    bars = ax.barh(names, vals, color=t["strong"])
    ax.set_xscale("log")
    for b, v, u in zip(bars, vals, units):
        ax.text(v * 1.08, b.get_y() + b.get_height() / 2, f"{v:,} {u}", va="center", fontsize=8, color=t["fg"])
    ax.set_xlim(1, 30000)
    ax.grid(axis="x", color=t["grid"], linewidth=0.5)
    ax.set_axisbelow(True)
    style(ax, t)
    ax.set_title("Layers of checking around TC (log scale)", loc="left", fontsize=11, color=t["fg"])
    save(fig, "02-defence-layers", theme)


def gaps(theme):
    import textwrap
    t = THEMES[theme]
    data = rows("curated/gaps.csv")
    sev = {"low": 0, "medium": 1, "high": 2}
    fig, ax = plt.subplots(figsize=(12, 7.5), facecolor=t["bg"])
    cells = {}
    for r in data:
        cells.setdefault((sev[r["effort"]], sev[r["severity"]]), []).append(r["gap"])
    for x in range(3):
        for y in range(3):
            first = y == 2 and x == 0
            ax.add_patch(plt.Rectangle((x, y), 1, 1, facecolor=t["bad"] if first else t["none"], alpha=0.25 if first else 1.0, edgecolor=t["bg"], linewidth=3))
            items = cells.get((x, y), [])
            body = "\n".join("- " + "\n  ".join(textwrap.wrap(g, 34)) for g in items)
            ax.text(x + 0.04, y + 0.95, body, va="top", ha="left", fontsize=8, color=t["fg"], linespacing=1.25)
    ax.set_xlim(0, 3)
    ax.set_ylim(0, 3)
    ax.set_xticks([0.5, 1.5, 2.5], ["low effort", "medium effort", "high effort"])
    ax.set_yticks([0.5, 1.5, 2.5], ["low impact", "medium impact", "high impact"])
    style(ax, t)
    ax.set_title("Verification gaps by impact and effort (shaded = do first)", loc="left", fontsize=11, color=t["fg"])
    save(fig, "06-gap-matrix", theme)


def bugs(theme):
    data = rows("curated/bugs.csv")
    finders = list(dict.fromkeys(r["found_by"] for r in data))
    cells = [["good" if r["found_by"] == f else "none" for f in finders] for r in data]
    status = [[(("fixed" if "fixed" in r["status"] else r["status"].split(" (")[0]) if r["found_by"] == f else "") for f in finders] for r in data]
    for i, r in enumerate(data):
        if r["status"].startswith("open"):
            cells[i] = ["bad" if r["found_by"] == f else "none" for f in finders]
    matrix("05-bugs-by-finder", "Which check found each bug (text = status)", [f"{r['id']}: {r['class']}" for r in data], finders, cells,
           ["good", "bad", "none"], ["found, fixed or PR open", "found, still open on develop", ""], theme, width=12, cell_text=status)


def babylon(theme):
    path = DATA / "curated/babylon_matrix.csv"
    if not path.exists():
        return
    data = rows("curated/babylon_matrix.csv")
    cols = [c for c in data[0].keys() if c != "check"]
    lv = {"present": "good", "partial": "weak", "absent": "none", "n/a": "none"}
    cells = [[lv[r[c]] for c in cols] for r in data]
    text = [[r[c] if r[c] in ("partial", "n/a") else "" for c in cols] for r in data]
    matrix("08-tc-vs-babylon", "Checks present: TC vs Babylon code reflection vs HAT", [r["check"] for r in data], cols, cells,
           ["good", "weak", "none"], ["present", "partial", "absent"], theme, width=9, cell_text=text)


def backends(theme):
    path = DATA / "curated/jls_backends.csv"
    if not path.exists():
        return
    data = rows("curated/jls_backends.csv")
    cols = ["CUDA", "OpenCL NVIDIA", "OpenCL Intel", "HIP", "Metal"]
    def lv(v):
        if v == "ok-m":
            return "good"
        if v == "ok-c":
            return "medium"
        if v.startswith("strict"):
            return "weak"
        if v.startswith("fixed"):
            return "bad"
        return "none"
    def tx(v):
        return {"ok-m": "", "ok-c": "code", "strict-m": "strict only", "strict-c": "strict only (code)", "design": "by design",
                "unknown": "?", "refused": "refused"}.get(v, v.replace("fixed:", "").replace("refused:fp64", "no fp64"))
    cells = [[lv(r[c]) for c in cols] for r in data]
    text = [[tx(r[c]) for c in cols] for r in data]
    labels = ["CUDA\nRTX 4090", "OpenCL\nRTX 4090", "OpenCL\nIntel UHD 770", "HIP\nRadeon R9700", "Metal\n(not run)"]
    matrix("09-jls-by-backend", "Java semantics by backend (develop; text = PR that fixes it)", [r["area"] for r in data], labels, cells,
           ["good", "medium", "weak", "bad", "none"], ["Java-exact, measured", "Java-exact, from code + lit", "Java-exact only under a strict plan",
                                                          "wrong on develop, fixed by PR", "by design / refused / unknown"], theme, width=11, cell_text=text)


for theme in THEMES:
    plt.rcParams.update({"font.family": "DejaVu Sans", "svg.fonttype": "none"})
    coverage(theme)
    layers(theme)
    conformance(theme)
    conformance_bars(theme)
    bugs(theme)
    gaps(theme)
    pass_reach(theme)
    babylon(theme)
    backends(theme)
print(sorted(p.name for p in OUT.glob("*.svg")))
