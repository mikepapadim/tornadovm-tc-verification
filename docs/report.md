# TornadoVM's compiler (TC) verification and compliance with Java's semantics

An audit of how TornadoVM's compiler (TC) is checked, how far it keeps Java's semantics on GPUs, what is
missing, and how that compares with OpenJDK Babylon. The bugs it found are fixed in public pull requests with
tests (§0). 
---

## 0. The answer in one page

**What TC guarantees, and what backs each guarantee:**

| Guarantee | Strength | Evidence |
|---|---|---|
| IR is well formed after every compile | Every JIT compile, at least twice | The verifier (21 rules, E2101–E2121) runs before ABI lowering and before structuring. |
| A kernel the device cannot run is refused, not miscompiled | Every JIT compile | 85 diagnostic codes (84 errors, 1 warning). UNSUPPORTED and BAILOUT fall back to the host, which keeps Java semantics. |
| Integer, conversion and comparison semantics are Java's on every backend | Always | Wrap-around printing, `java_idiv`, masked shifts, saturating `f2i`. The 19-case probe matches on all devices for all integer cases (see §8 for the vendor exceptions). |
| Floating point is Java's | **Only under a strict plan** | FMA is on by default. OpenCL builds with `-cl-fast-relaxed-math` and Metal with fast math. Strict: 18/19 on the 4090 (CUDA and OpenCL). |
| The generic optimiser keeps meaning | Tests and CI only | PassEquivalence (TC-E9004): 218 functions, about 700 inputs, 0 mismatches. It catches TC-2 and TC-9 when those fixes are reverted. |
| Frontend + inliner + optimiser = JVM | Tests and CI only | JvmEquivalenceTest. Unittests corpus: 471 kernels, 9,701 runs, 0 mismatches. an external NN library: 188 kernels, 3,013 runs, 0 mismatches. |
| Barriers and warp operations are reached by all threads | Every JIT compile (warning) | TC-W4020; TC-E4020 under `-Dtornado.tc.divergence=error`. Sweeps: CUDA 2,432 tests (1 true positive), OpenCL 2,446 tests (0), an external NN library, 778 tests (0). |
| Lowering, structuring and codegen keep meaning | **Nothing static** | Only lit text, device compilers that merely compile (skipped in CI), and GPU test runs. |

**Bugs this audit found, all fixed in PRs with tests:**

| PR | Bug | Impact | Status |
|---|---|---|---|
| #1460 | `rsqrt` rewrite under strict / Java-exact math | 1 ulp off, CUDA and OpenCL | reproduced and fixed |
| #1463 | Direct `StrictMath` under a default plan contracted into FMA | up to 47% of `pow` results off on OpenCL | reproduced and fixed |
| #1461 | Metal CAS used a single weak exchange | a spurious failure reads as success and loses the update | found by code reading, MSL type-checked, no Mac |
| #1462 | OpenCL NaN tests spelled as `x != x` under fast math | hardening; not reproduced on NVIDIA 610 or Intel UHD | lit + tests un-skipped |
| #1464 | Stale Javadoc, dead TC-E3206, unread `contract` attribute, unregistered `TestTcDynamicShapes` | cleanup | — |
| #1453 (doc commit) | Semantics doc claimed that parameters never alias | doc fix | — |

The earlier Rattle PRs #1455–#1458 fixed these bugs:
- `tornado-test --device` built a bad JVM command line;
- i8/i16 unroll wrap;
- the NaN payload was lost in IR text;
- an early return before a barrier in QuantizationTests.

**Still wrong on `develop`, from the conformance rerun:**

| Case | Where | Cause | Workaround PR |
|---|---|---|---|
| `abs-nan-greater` | CUDA and NVIDIA OpenCL | ptxas folds `fabsf(NaN) > -1` to true | #1337 |
| `rotate-by-abs` | Intel UHD | Intel's compiler mishandles `abs` | #1338 |

#1337 and #1338 were closed without merging on 2026-12-09. They were **reopened and rebased on 2026-12-19**.

With all fixes applied (#1337, #1338, #1460–#1464 merged together), the probe gives:

| Device | default | strict |
|---|---|---|
| RTX 4090, CUDA | 17/19 | 19/19 |
| RTX 4090, OpenCL | 18/19 | 19/19 |
| Intel UHD 770 | 15/19 | 16/19 |

The only misses left are contraction under the default plan, which is by design, and fp64 cases the UHD refuses. On OpenCL, `abs-nan-greater` under the default plan needs #1337 and #1462 together; neither fixes it alone.

**Babylon comparison (§13):** Babylon verifies model structure at build time but not operand types; its interpreter and differential tests are test-only. HAT emits Java operators as raw C (`>>>` as `>>`, no shift masks, no NaN-aware min/max, no contraction control) and has no divergence or bounds checks.

**Biggest structural gap:** semantic checking stops at the generic optimiser. Everything from TornadoVM lowering to the C text the driver compiles is checked only by text matching and by running on GPUs.

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/01-pipeline-coverage-dark.svg"><img alt="coverage" src="../figures/01-pipeline-coverage.svg"></picture>

---

## 1. Mindset: the trust base and the oracle

A compiler engineer's first question is not "is it tested" but **"what is trusted, and what is the oracle?"**

**The oracle is the JVM.** TC compiles Java bytecode. Java has a precise semantics (JLS/JVMS) and a reference implementation that runs on the same machine. So for any closed, deterministic kernel, "correct" has a mechanical definition: the same bits as `java` computes. Every strong check in this report reduces to that comparison, applied at a different point:

| Point where the JVM is compared | Check |
|---|---|
| IR (no GPU) | JvmEquivalenceTest |
| between passes | PassEquivalence; the interpreter stands in for the JVM, and BitsTest and JvmEquivalence tie the interpreter to the JVM |
| on the device | tornado-unittests, the JavaExact probe, tornado-fuzz phase 3 |

**What TC trusts without checking:**

1. **The device compilers.** NVRTC/ptxas, the OpenCL drivers, the Metal compiler, hipRTC. This is the biggest component of the trust base. It is also where the open bugs live (ptxas NaN fold, Intel abs, NVRTC 13 sm_120 `abs.s32`). TC answers with *defensive spelling*: printing wrap-around through unsigned types, NaN tests on the bits, `max(x,-x)`. That is a policy, not a proof.
2. **The runtime's facts.** `noalias` (checked at launch in `TcArguments`), lengths, and the worker grid. The compiler consumes them as truths.
3. **Its own lowering and emitters**, beyond structural verification.
4. **The interpreter**, which is the oracle for pass equivalence. It is cross-checked against the JVM (JvmEquivalence) and against Java's operators (BitsTest), so this trust is earned.

**Refuse rather than guess.** TC's design rule is that anything it cannot compile with Java's meaning is refused with a code, never approximated:
- object allocation;
- exceptions, except device-function error modes;
- recursion;
- null;
- reference arrays;
- `monitorenter`.

UNSUPPORTED and BAILOUT refusals fall back to the host, which is Java. In effect, the host fallback is the "verification" of everything TC does not accept.

**Undefined behaviour is pushed to the edges, explicitly.**
- TC-SSA has no UB and no poison, except where Java itself would throw: a zero divisor, out-of-bounds access, the null cases.
- Those are *undefined in kernels by design*. The interpreter traps on them, so the tests skip such inputs instead of asserting garbage.
- This is a deliberate deviation from the JLS: Java throws, and a GPU thread cannot.

**Defence in depth, not one proof.** No single layer is a correctness proof, and no layer claims to be one. The value is in how the layers overlap:

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/02-defence-layers-dark.svg"><img alt="layers" src="../figures/02-defence-layers.svg"></picture>

## 2. The pipeline and where each check sits

```
bytecode ─► frontend ─► TC-SSA ─► inline ─► standard passes ─► specialise/tiles/atomics/reduce/parallel
        ─► divergence ─► legality ─► local-arrays ─► abi ─► post-ABI passes ─► math passes (narrowing,
        peepholes, fma-remat, native-half) ─► structurize (TC-S) ─► emit (CUDA C / OpenCL C / MSL / HIP)
        ─► device compiler ─► GPU
```

The coverage map (figure 1) shows the pattern:
- **Structural verification and legality run on every JIT compile.**
- **Semantic checks reach only the frontend and the generic optimiser.**
- **Device tests are the only check that spans the whole pipeline.**

## 3. Structural checks

**Verifier** (`tc-ir/.../Verifier.java`, 539 LOC, 21 codes E2101–E2121). It checks:
- terminators;
- branch argument count and types;
- dominance of uses, skipping unreachable blocks;
- operand and result types;
- return types;
- values from another function;
- void use;
- Java-level constructs after ABI lowering (E2112);
- shared memory outside a kernel;
- stores to constant memory;
- unknown intrinsics;
- entry-block predecessors;
- attributes;
- `alloca` size and address space;
- tiles.

When it runs:
- JIT: `verify.pre-abi` plus `verify.end`. Per-pass verification (`tornado.tc.verify=each`) is off at run time because it costs about 15% of compile time.
- Tests and tools: verification after every pass (`TcOptions.DEFAULTS.verifyEach=true`); a failure names the pass (TC-E9001).

Gaps:
- Callee signatures are not checked (`Verifier.java:385`).
- 8 of the 21 verifier codes have no `expected-error` lit test (`data/verifier_coverage.csv`): E2106, E2110, E2111, E2115, E2117, E2119, E2120, E2121.

**Lit/FileCheck.** 144 test files with 5,204 CHECK lines (`data/lit_tests.csv`). 81 of them are in tc-codegen: CUDA 27, HIP 20, Metal 18, OpenCL 16. RUN lines that pipe into a device compiler (`nvcc-ptx`, `clbuild`, `hiprtccheck`, `mslcheck`, `metalc`) are skipped when the tool is absent, which it always is in the GitHub-hosted no-GPU job.

**SourceRules:** no Graal/JVMCI/ASM imports, licence headers.

## 4. Target legality

`Legality.java` refuses, against `TargetCaps`:
- fp64 on a device without it (E4012);
- fp16 on a device without it (E4013);
- warp operations on a SIMD width other than 32 (E4015);
- device launch where kernels cannot launch kernels (E4016);
- MMA or `cp.async` below sm_80 (E4017);
- FP8 below sm_89 or old NVRTC (E4018);
- local-memory waits on 64-lane wavefronts (E4019).

Lowering steps refuse what they cannot express:
- E3001: irreducible control flow;
- E1009: recursion;
- E3201–E3205: parallel, reduction and atomics shapes.

Local memory size is deliberately not checked; the driver is the authority (`Legality.java:72`).

Diagnostics:
- 85 registered codes: 20 INVALID_KERNEL, 25 UNSUPPORTED, 6 BAILOUT, 34 INTERNAL (`data/error_codes.csv`).
- `ErrorCodesTest` enforces that every code raised is registered and has a hint.
- One code was registered but never raised (E3206); #1464 removes it.

## 5. Semantic checks (no GPU)

| Check | What it compares | Inputs | Reach | Result |
|---|---|---|---|---|
| IR interpreter (`tc-ir/interp`, #1453) | — (the oracle) | — | single thread; traps on UB | BitsTest checks scalar ops against Java's |
| PassEquivalence (#1454) | IR before vs after each pass that changed it | 12 seeded inputs (edge + random), threads 0–3 | `PassManager.standard()` only | 218 functions / about 700 inputs / 0 mismatches; catches TC-2 and TC-9 reverted |
| JvmEquivalenceTest (#1459) | JVM vs interpreted IR, at the frontend stage and after inline + standard | 24 inputs, arrays of 16; KernelContext kernels as 16 threads of one group | frontend, inliner, standard passes | frontend kernels 62/1,296/0; unittests 471/9,701/0; an external NN library 188/3,013/0 |
| Divergence (#1452) | uniformity lattice + post-dominator influence regions | — | every JIT compile with a convergent operation | 0.4–0.6% of TC compile time |

What the semantic checks do not see is shown in figure 7: NoWrapInference, FloatNarrowing, MathPeepholes, FmaRemat, NativeHalf, every TornadoVM lowering step, the structurizer and the emitters. The G2 bug (rsqrt under strict) lived in exactly that blind spot, in MathPeepholes.

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/07-semantic-check-reach-dark.svg"><img alt="reach" src="../figures/07-semantic-check-reach.svg"></picture>

## 6. Device evidence

**tornado-unittests.**
- 2,446 tests on the 4090 OpenCL backend. Run through `tornado-test`.
- PRs run `--quickPass` on the CI GPU (RTX 5070 Ti, sm_120); nightly runs cover every device.
- TC-specific suites: `TestTcCompilerBugs` (TC-1..12, S-1, and now G2/G4), `TestFuzzRegressions`, `TestCudaCodegenRegressions`, and `TestMath`, which mostly uses tolerances.

**tornado-selftest.**
- 20 checks.
- Bit-exact except a sqrt tolerance under OpenCL fast math and MMA tolerances.
- **Not run in CI.**

**tornado-fuzz** phases 1–3.
- Phase 3 builds typed programs as KernelContext and @Parallel kernels.
- Its oracle has a 1e-3 tolerance for float.
- **Not in CI.** Earlier runs: TC 999/1,000 programs on CUDA and on OpenCL.

**compute-sanitizer** (racecheck, memcheck, initcheck, synccheck) through `scripts/tornado-fuzz-sanitize.py`: manual, CUDA only.

## 7. External and formal tools (outside the repo)

| Tool | What it did | Result | Source |
|---|---|---|---|
| SentryWard | race and barrier check on PTX | 330 kernels: race-free 204 before the @Reduce fix, 267 after (62 kernels were racy from one TC bug) | issue #1256 |
| SentryWard reference equivalence | checked against PyTorch in ideal real arithmetic | 18 of 21 kernels | issue #1256 |
| VerCors 2.4.0 | deductive proofs | 3 proofs; refused the pre-fix reduction and 2 seeded mutants | issue #1256 |
| TileCheck (z3) | tile kernels | 175 of 193 verified, 0 violations | issue #1256 |
| Z3 SMT pilot for Canonicalizer integer identities | — | **unmerged**, on `origin/codex/tc-verification-pilot` | — |

None of these is a proof of TC. They prove properties of individual compiled kernels.

## 8. JLS conformance

**The 19-case probe, rerun today** (`repro/conformance/`, `data/conformance.csv`). The matrix is in figure 3 and the per-mode totals in figure 4.

| Device | ub (signed C, pre-TC) | TC default | TC strict |
|---|---|---|---|
| CUDA RTX 4090 | 14 | 16 | 18 |
| OpenCL RTX 4090 | 15 | 17 | 18 |
| OpenCL UHD 770 | 12 | 14 | 15 (3 refused, no fp64) |
| HIP Radeon AI PRO R9700 (gfx1201) | 16 | 18 | 19 |

- The integer cases that `ub` gets wrong (`long-compare-overflow`, `int-add-overflow-test`) are exactly what TC's wrap-around printing exists for.
- `mul-add-rounding` and `half-mul-add` differ only under the default plan, because FMA is on by design.
- The two remaining misses are vendor bugs, and their workarounds are the closed PRs #1337 and #1338.

![conformance](figures/03-jls-conformance.svg)

**Conformance by area and backend.** Each cell is measured on that device unless it says *code*. The **Metal** column comes from the emitted MSL, the lit tests and `mslcheck` (clang against a mock `metal_stdlib`); no Mac was available. "Wrong on develop, fixed by PR" cells are bugs this audit or the reopened workarounds fix. The HIP column is from an R9700 (gfx1201, ROCm 10.3) using the HIP backend only:
- develop: 2,439 tests in `--quickPass`, 2 failures (Mandelbrot and JuliaSets, the same as on CUDA);
- with all fixes: 2,450 tests, the same 2 failures;
- all 82 codegen lit tests also compile through hipRTC.

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/09-jls-by-backend-dark.svg"><img alt="Java semantics by backend" src="../figures/09-jls-by-backend.svg"></picture>

| Area | CUDA | OpenCL NVIDIA | OpenCL Intel | HIP | Metal |
|---|---|---|---|---|---|
| int/long wrap, `/` `%` MIN/-1, shifts, narrowing, `f2i` | measured | measured | measured | measured | code |
| `Math.abs` | measured | measured | **#1338** (`rotate-by-abs`) | measured | code |
| NaN compares | **#1337** (`abs-nan-greater`) | **#1337 + #1462** | measured | measured | code (`isnan`) |
| `Math.min/max` NaN and −0.0 | measured | measured | measured | measured | code |
| FP rounding (no FMA) | strict only | strict only | strict only | strict only | strict only (code) |
| half arithmetic | strict only | measured | measured | measured | not known |
| `1/sqrt` under strict | **#1460** | **#1460** | **#1460** | **#1460** | **#1460** |
| `StrictMath` bit-exact | **#1463** | **#1463** | no fp64 | **#1463** (sin 316/65,536 off before) | no fp64 |
| `compareAndSet` strong | measured | measured | measured | measured | **#1461** |
| subnormals | code (no FTZ) | strict only | strict only | code | flushed by the hardware |
| double precision | yes | yes | refused (E4012) | yes | refused (E4012) |
| division by zero, bounds, null, exceptions | by design | by design | by design | by design | by design |

HIP needs no vendor workaround in this probe. The AMD compiler keeps `abs-nan-greater` and `rotate-by-abs` correct on develop, so HIP strict is 19/19 even before the fixes.

**Conformance by area.** Detail with file:line is in [`docs/jls-map.md`](jls-map.md).

| Area | JLS | TC | Status |
|---|---|---|---|
| int/long `+ - *` wrap | 15.17.1, 15.18.2 | computed in the unsigned type (`CEmitter.wrapsLikeJava`); `nsw` only where TC proved no overflow | conformant |
| `/`, `%`, MIN/-1 | 15.17.2–3 | `java_idiv/irem/ldiv/lrem` helpers | conformant |
| division by zero | 15.17.2 (throws) | undefined in kernels; guarded only in device functions with `--errors` | deviation by design |
| shifts | 15.19 | masked counts, `>>>` via unsigned | conformant |
| narrowing / widening / char | 5.1.2–3 | sext/zext/trunc | conformant |
| float→int | 5.1.3 | `f2i.sat` + NaN→0 | conformant |
| FP rounding | 15.4 (strict since 17) | strict plan only; default allows FMA, OpenCL fast-relaxed-math, Metal fast math | deviation by design (default) |
| `Math.min/max` NaN and −0.0 | API | `java_fmin*` helpers; OpenCL uses bit tests | conformant |
| NaN compares | IEEE | Metal `isnan`; OpenCL plain until #1462 | hardening in #1462 |
| `1/sqrt` | — | `rsqrt` even in strict until #1460 | **fixed #1460** |
| `StrictMath.*` | API (bit-exact) | FdLibm inlined; contracted under the default plan until #1463 | **fixed #1463** |
| `Math.sin` etc. | API (1–2 ulp) | device library by default; `--java-math` gives FdLibm | conformant-ish (no ULP check) |
| half | `Float.float16ToFloat` | NativeHalf exact for `+ - *` (Figueroa) | conformant |
| array bounds | 15.10.4 (throws) | no checks; undefined | deviation by design |
| null | 15.12.4.4 | refused (E1002) | refused |
| exceptions | 14.18, 14.20 | refused (E1001/E1011/E3506) → host fallback | refused |
| atomics | `j.u.c.atomic` (seq-cst) | relaxed device atomics; Metal CAS was weak until #1461 | deviation by design; **fixed #1461** |
| `@Reduce` floating-point order | sequential | tree reassociation | deviation by design |
| memory model, volatile | 17 | not modelled | deviation by design |

## 9. Floating-point policy

| | default | strict plan (`withStrictFloatingPoint`) | `tornado.tc.java.math` |
|---|---|---|---|
| FMA (`tornado.enable.fma`) | on (fma-remat + device contraction) | off: `__fmul_rn` on CUDA, `FP_CONTRACT OFF` / `fp contract(off)` | off |
| OpenCL build | `-cl-mad-enable -cl-fast-relaxed-math` | both dropped; `-cl-fp32-correctly-rounded-divide-sqrt` | as default flags, but FMA off |
| CUDA build | NVRTC default (fmad) | `--fmad=false` | — |
| Metal | fast math | `METAL_COMPILE_STRICT` | refused |
| `rsqrt` peephole | on | **off (#1460)** | **off (#1460)** |
| `StrictMath` | **strict per compilation (#1463)** | strict | strict |
| subnormals | device default (OpenCL fast math flushes; Apple flushes float in hardware) | device default | device default |

**Rewrites that are sound in every mode:**
- `x/2^k → x·2^-k` when the reciprocal is normal;
- exact identities (`x+(-0.0)`, `x*1`);
- FloatNarrowing where Figueroa's theorem applies;
- NativeHalf for `+ - *`.

**Unsound unless relaxed:** `rsqrt` and contraction.

## 10. Bug history: which check found what

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/05-bugs-by-finder-dark.svg"><img alt="bugs" src="../figures/05-bugs-by-finder.svg"></picture>

**Pattern:** every class of check found bugs the others missed.
- The A100 device validation found the original TC-1..12.
- Static race analysis found the reduction race.
- The divergence check found the barrier early-return.
- The JLS audit found G2/G4 (by running on the device) and G3 (by reading code).
- Fuzzing and the conformance probe found the vendor bugs.

**Re-detection today:**
- PassEquivalence re-detects TC-2 and TC-9 with no GPU.
- The other TC-n bugs are re-detected only by lit text and device tests.

## 11. Gaps

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/06-gap-matrix-dark.svg"><img alt="gaps" src="../figures/06-gap-matrix.svg"></picture>

**Do first (high impact, low effort):**
1. **Merge #1337/#1338 (reopened 2026-12-19).** Without them, `develop` gives Java-wrong answers for NaN-vs-`abs` on NVIDIA and for `abs`/rotate on Intel. The fuzz data (seeds 500832, 503665) shows real integer miscompiles on CUDA too.
2. **Put tornado-selftest (java + strict-fp groups), a fixed-seed tornado-fuzz phase 3 slice, and the JavaExact probe into GPU CI.** They are cheap and catch exactly the vendor and FP class of bug.

**Next:**
3. Extend PassEquivalence to the math passes. The interpreter already models them, and G2 lived there.
4. Make the interpreter understand the post-ABI form, then check `abi`, `parallel`, `reduce` and `local-arrays` lowering.
5. Bring device-compiler RUN lines into a GPU lit job.

**Big ticket:**
6. Translation validation of structurize and emit. Interpret TC-S, or compile the emitted C with a host C compiler under `-fwrapv`-free UB sanitizers on the CPU, and compare with the interpreter.
7. A multi-thread interpreter: barriers, shared memory, atomics. This gives race and barrier oracles without a GPU (Rattle step 4).
8. Index-range analysis and host-checked preconditions (Rattle step 5).
9. A ULP harness for device math against `StrictMath`.

## 12. Roadmap

| # | Item | Closes | Cost |
|---|---|---|---|
| 1 | Merge #1337/#1338 (reopened) | vendor NaN/abs miscompiles | low |
| 2 | GPU CI: selftest java/strict-fp, JavaExact, fuzz slice, sanitizer nightly | FP and vendor regressions | low |
| 3 | PassEquivalence over the math passes | unsound FP rewrites (G2 class) | low |
| 4 | Post-ABI interpreter + lowering equivalence | lowering miscompiles | medium |
| 5 | Lit job on the GPU runner (nvcc, clbuild) | emitted C that does not compile | low |
| 6 | Multi-thread interpreter | barrier and race bugs (reduction-race class) | medium |
| 7 | Translation validation of emit (TC-S interpreter, or CPU-compiled C vs interpreter) | codegen miscompiles | high |
| 8 | Bounds/index analysis + preconditions | OOB | medium |
| 9 | Merge the SMT pilot, extended to all Canonicalizer rules | fold soundness | medium |

## 13. Comparison with OpenJDK Babylon (code reflection + HAT)

**Commit and method.** Babylon main `b08e2aec176` (2026-12-18), pulled and rebuilt today. The comparison comes from reading the source, cited file:line in [`docs/babylon-study.md`](babylon-study.md). Four claims were re-checked by hand:
- the `>>>` mapping;
- the OpenCL build options;
- the `double`→`float` cast;
- the Java backend's "We need NDRange".

Nothing on the HAT side was run on a device. The point is to describe which checks exist, not to grade the project: Babylon is an incubating platform, and HAT is a research toolkit on top of it.

<picture><source media="(prefers-color-scheme: dark)" srcset="../figures/08-tc-vs-babylon-dark.svg"><img alt="babylon" src="../figures/08-tc-vs-babylon.svg"></picture>

**Babylon code reflection (`jdk.incubator.code`)** checks the *shape* of a model when a body is built. Every transform rebuilds bodies, so it checks after every transform too. It checks:
- terminators;
- branch argument **count**;
- operand reachability;
- dominance of every use (`Body.java:679-897`, `Block.java:861-905`).

It does **not** check:
- operand or result types of ops (`JavaOp.java:1854-1885` stores operands as given);
- block-argument types against parameter types (`Body.java:748` compares counts only);
- that a conditional branch's predicate is boolean.

Type correctness comes from javac: models are built after attribution and flow analysis (`JavaCompiler.java:1485-1497`). Models built by hand or by a transform get no type check.

The interpreter, the fuller verifier and the differential tests exist **only in the test tree**:
- `test/jdk/jdk/incubator/code/lib/Interpreter.java`;
- `.../bytecode/lift/Verifier.java`.

The interpreter is a clean oracle: it executes ops through Java's own operators, so wrap-around, `ArithmeticException`, shift masks and NaN come from the JVM. It is used in about 57 tests. Only `CoreBinaryOpsTest` compares the interpreter against generated bytecode on edge values (MIN, MAX, 0, -1, NaN, ±∞). There is no fuzzing and no per-transform equivalence check.

**HAT** turns the model into OpenCL C, CUDA C or PTX text.
- **Integer semantics are left to C:**
  - `/` and `%` are emitted raw;
  - shift counts are not masked (undefined behaviour in CUDA C++ for counts ≥ the width);
  - **`>>>` is emitted as `>>`**, which is arithmetic on signed types and so wrong for negative values (`CodeBuilder.java:847`);
  - `(int) f` is a plain C cast;
  - a conversion to `double` is printed as a cast to `float` (`C99HATKernelBuilder.java:792-796`, with the comment "why double to float?").
- **Floating point:**
  - OpenCL programs are built with no options (`clBuildProgram(program, 0, nullptr, nullptr, …)`): no fast math, and no contraction control either;
  - NVRTC gets no `--fmad=false`, so its default contraction applies;
  - `Math.max/min` map to C `max/min`, with no Java NaN or −0.0 handling.
- **Checks HAT does not have:**
  - no barrier or divergence check (`KernelContext.barrier()` is an empty marker);
  - no device bounds checks;
  - no up-front acceptance pass for SIMT kernels: unsupported constructs fail in codegen or in the native compiler.
- **Tests:**
  - 206 `@HatTest` methods on OpenCL and CUDA, compared against plain Java loops;
  - float tolerances from 1e-4 to 0.1, and precision misses are reported separately rather than failing;
  - no edge-value inputs;
  - both Java reference backends throw "We need NDRange" at this commit.

**What TC has that Babylon/HAT do not, as checks:**
- Java integer and NaN semantics spelled explicitly in the generated code;
- a shipped interpreter used as an oracle, and per-pass equivalence;
- a barrier/divergence check;
- a typed verifier;
- a catalogue of stable diagnostic codes;
- fuzzing against the JVM;
- a plan-level FP-strictness switch that controls both the emitted code and the build flags.

**What TC could borrow:**
1. **Interpreting through the JVM's own operators.** Babylon's interpreter dispatches `div(int,int)` to a Java method whose body is `l / r`. TC's interpreter re-implements the semantics in `Bits.java` and needs `BitsTest` to tie it back to Java. Dispatching TC's scalar ops through Java method handles would make that tie exact by construction.
2. **Structural checks inside the builder.** TC verifies between stages. Babylon rejects an ill-formed body at `build()`, so a transform cannot even produce one. TC's `IrBuilder` could check terminators and branch arity eagerly, which costs little and localises bugs to the pass that created them.
3. **A whole-class-library round trip.** `TestSmallCorpus` lifts and regenerates every method of `java.base`. TC's frontend could be smoke-tested the same way: translate every static method of `java.base` that fits the kernel subset, verify it, and run it through JvmEquivalence. That is far more input than the 117 test kernels.

**What a Babylon-based GPU path would need before it could claim Java semantics:** the TC-style integer spellings (masked shifts, an unsigned `>>>`, `MIN/-1`, saturating `f2i`), NaN-aware min/max, a strict-FP mode that controls both the emitted code and the build flags, and a divergence check. TC's Babylon frontend spike (#1304) shows one way: Babylon as the frontend and TC as the backend, so that a code model gets TC's checks.

---

### Appendix: reproduce

| Path | How to rebuild it |
|---|---|
| `data/*.csv` | `scripts/collect.py <TornadoVM checkout> 9ca44a12f9 data` |
| `figures/*.svg` | `scripts/make_figures.py data figures` (light and `-dark` variants) |
| `repro/conformance` | JavaExact probe; `tornado --jvm="-Dexact.device=1:0" -cp classes JavaExact [strict]` |
| `repro/g1`, `repro/g4` | NaN-compare and StrictMath probes, with logs from before and after the fixes |
| `findings/` | one slide-ready claim per file |
