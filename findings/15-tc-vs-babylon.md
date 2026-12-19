# TC vs OpenJDK Babylon / HAT: which checks exist

**Claim:**
- Babylon's code reflection checks the structure of a model when it is built. Its interpreter, its full verifier and its differential tests live only in the test tree.
- HAT emits Java operators as C operators, with no Java integer, NaN or FP-strictness guards, no divergence check and no device bounds checks.

**Evidence:** Babylon `b08e2aec176` (2026-12-18), file:line in the full report.
- `>>>` is emitted as `>>` (`hat/.../CodeBuilder.java:847`).
- OpenCL is built with no options (`opencl_backend.cpp:234`).
- A conversion to `double` is printed as a cast to `float` (`C99HATKernelBuilder.java:794`).
- The HAT tests use float tolerances from 1e-4 to 0.1.

**Figure:** `figures/08-tc-vs-babylon.svg`

**So what:** Babylon gives Java a model of code. Java *semantics* on the GPU are a property of the backend, and that is the part TC's checks cover. The two compose: Babylon as the frontend, TC as the backend (#1304).

**What TC could borrow:**
- an interpreter that dispatches through Java's own operators;
- eager structural checks in the IR builder;
- a whole-`java.base` round trip as a frontend corpus.

**Slide note:** neutral wording. These are incubating projects with different goals. Show the matrix, not a ranking.
