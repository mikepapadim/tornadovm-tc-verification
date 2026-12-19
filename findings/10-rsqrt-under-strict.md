# Bug: rsqrt under strict floating point (fixed in #1460)

**Claim:** `withStrictFloatingPoint()` and `--java-math` turned FMA off but kept the `1/sqrt → rsqrt` rewrite.

**Evidence:** on the RTX 4090 under a strict plan:
- CUDA: `1/sqrt(1.37f)` gave `0x3f5ab72e` where the JVM gives `0x3f5ab72f`.
- OpenCL (double): 1 ulp off.

The fix turns the math optimisations off in both modes. A device test compares 4,096 inputs bit for bit.

**So what:** "strict" has to mean every rewrite, not only FMA. The rewrite was in a pass the semantic checks do not reach.
