# Two vendor miscompiles still give Java-wrong answers on develop

**Claim:**
- **NVIDIA:** ptxas folds `fabsf(NaN) > -1` to true. This shows on CUDA and on NVIDIA's OpenCL, in every mode.
- **Intel:** the OpenCL compiler mishandles `abs` feeding a rotate. This shows on the UHD 770 in every mode.

**Evidence:**
- JavaExact rerun, 2026-12-19: `abs-nan-greater` and `rotate-by-abs` (figure 3).
- The workaround PRs, #1337 and #1338, were closed without merging on 2026-12-09.

**So what:** the device compiler is the largest part of the trust base. TC can only defend by spelling code defensively, and these two defences are not on develop.
