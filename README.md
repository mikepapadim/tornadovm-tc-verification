# TornadoVM's compiler (TC) verification and compliance with Java's semantics

How TC is checked, where it keeps Java's semantics on GPUs, what is still unchecked, and how it compares with
OpenJDK Babylon. Every gap found became a public pull request with a test. Full write-up: [docs/report.md](docs/report.md).

## Java semantics, per backend

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/09-jls-by-backend-dark.svg"><img alt="Java semantics by backend" src="figures/09-jls-by-backend.svg"></picture>

Integers, conversions and comparisons are Java-exact on every backend. Floating point is exact under a
strict plan. Each orange cell is a bug that a PR fixes. Metal has only been checked from the code.

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/04-conformance-by-mode-dark.svg"><img alt="JLS probe by mode" src="figures/04-conformance-by-mode.svg"></picture>

## Where the checks run

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/01-pipeline-coverage-dark.svg"><img alt="Checks per pipeline stage" src="figures/01-pipeline-coverage.svg"></picture>

Semantic checks (an IR interpreter, per-pass equivalence, and comparison with the JVM) cover the frontend
and the optimiser. Since #1470, Oclgrind, a simulated OpenCL device, runs the emitted kernels in the no-GPU
CI. It checks them against the JVM and reports out-of-bounds accesses, races and uninitialised reads.

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/07-semantic-check-reach-dark.svg"><img alt="Semantic check reach" src="figures/07-semantic-check-reach.svg"></picture>

## What the checks found

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/05-bugs-by-finder-dark.svg"><img alt="Bugs by the check that found them" src="figures/05-bugs-by-finder.svg"></picture>

| PR | Fix | Status |
|---|---|---|
| #1452 | barrier/warp divergence check (TC-W4020) | merged |
| #1456, #1458, #1462 | i8/i16 unroll wrap, early return before a barrier, OpenCL NaN tests | merged |
| #1453, #1454, #1459 | TC-SSA semantics + interpreter, per-pass equivalence (TC-E9004), JVM differential | open |
| #1460, #1463 | `rsqrt` and `StrictMath` exact under strict FP | open |
| #1461 | Metal compare-and-swap no longer loses an update | open |
| #1337, #1338 | workarounds for NVIDIA (`fabsf(NaN)`) and Intel (`abs`) compiler bugs | open (reopened) |
| #1466 | Java array bounds checks, opt-in: `-Dtornado.tc.bounds.check=true` | open |
| #1467–#1470 | Oclgrind as a device; OpenCL NaN→int guard; selftest argument fix; Oclgrind CI job | open |
| #1472, #1473 | a race in test kernels; write-only buffers read by kernels | open |

## Still unchecked

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/06-gap-matrix-dark.svg"><img alt="Gaps by impact and effort" src="figures/06-gap-matrix.svg"></picture>

## Compared with Babylon

<picture><source media="(prefers-color-scheme: dark)" srcset="figures/08-tc-vs-babylon-dark.svg"><img alt="TC vs Babylon/HAT" src="figures/08-tc-vs-babylon.svg"></picture>

Babylon's code model checks structure when a model is built. HAT emits Java operators as plain C, without
Java's integer, NaN or floating-point-strictness rules, and has no divergence or bounds checks.
Details: [docs/babylon-study.md](docs/babylon-study.md).

---
Data in `data/`; figures rebuilt by `scripts/make_figures.py data figures`; one claim per file in `findings/`;
reproducers in `repro/`; JLS-to-code map in [docs/jls-map.md](docs/jls-map.md).
