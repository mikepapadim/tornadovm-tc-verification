# Semantic checks stop at the generic optimiser

**Claim:** interpreter-based checks cover the frontend, the inliner and `PassManager.standard()`. They do not cover the 5 math passes, any TornadoVM lowering step, the structurizer or the emitters.

**Evidence:** `figures/07-semantic-check-reach.svg`
- Checked: 7 standard passes, plus the inliner.
- Not checked: NoWrapInference, FloatNarrowing, MathPeepholes, FmaRemat, NativeHalf, specialise/reduce/parallel/abi lowering, structurize, emit.

**So what:** the rsqrt-under-strict bug (#1460) lived in MathPeepholes, which is exactly this blind spot.

**Slide note:** draw the pipeline with a green bar under the first third and grey after it.
