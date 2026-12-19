# Roadmap

1. Decide #1337/#1338 (vendor workarounds). Low cost.
2. GPU CI jobs: selftest java/strict-fp, JavaExact, a fuzz slice, a nightly sanitizer run. Low cost.
3. PassEquivalence over the math passes. Low cost.
4. A post-ABI interpreter, then lowering equivalence. Medium cost.
5. A GPU lit job (nvcc, clbuild). Low cost.
6. A multi-thread interpreter covering barriers, shared memory and atomics (Rattle step 4). Medium cost.
7. Translation validation of emit. High cost.
8. Index-range analysis and preconditions (Rattle step 5). Medium cost.
9. Merge and extend the Canonicalizer SMT pilot. Medium cost.

**Figure:** `figures/06-gap-matrix.svg`
