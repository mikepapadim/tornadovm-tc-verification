# The divergence check found a real barrier bug and no false alarms in external code

**Claim:** a uniformity analysis with post-dominator influence regions reports barriers or warp operations that only some threads reach.
- Default: warning TC-W4020.
- `-Dtornado.tc.divergence=error`: refusal TC-E4020.
- `off`: the check is skipped.

**Evidence:**

| Corpus | Tests | Refusals |
|---|---|---|
| CUDA error-mode sweep | 2,432 | 1, a true positive: an early return before a barrier in QuantizationTests, fixed in #1458 |
| OpenCL | 2,446 | 0 |
| External NN library | 778 | 0 |

- 6 earlier false positives were fixed in the analysis.
- Cost: 0.4–0.6% of TC compile time, about 35 µs per kernel that has a barrier, and nothing for other kernels.

**So what:** a barrier only some threads reach can hang the GPU, and until this check it compiled without a word.

**Slide note:** `if (lid >= size) return; ... barrier();` → TC-W4020 at compile time.
