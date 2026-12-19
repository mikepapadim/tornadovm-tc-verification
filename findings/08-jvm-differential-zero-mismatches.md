# JVM vs IR: 0 mismatches over 14,000 runs

**Claim:** the frontend plus the optimiser preserve Java semantics on every kernel the interpreter can model.

**Evidence:** 0 mismatches on every corpus (#1459).

| Corpus | Kernels | Runs |
|---|---|---|
| Frontend test kernels | 62 | 1,296 |
| tornado-unittests | 471 | 9,701 |
| External library | 188 | 3,013 |

- KernelContext kernels run as 16 threads of one work-group.
- An injected `iushr`→`shr` fault is caught.

**So what:** the Java→IR translation is checked against Java itself, not against expectations someone wrote down.

**Slide note:** list what it skips: shared memory, barriers, atomics, inexact math.
