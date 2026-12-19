# Integer semantics are Java's on every backend

**Claim:** wrap-around arithmetic, `MIN/-1`, shift masks, `>>>` and saturating float-to-int match the JVM on CUDA, OpenCL and Intel, in every mode.

**Evidence:**
- JavaExact probe: every integer case matches on all 3 devices in the default and strict modes.
- With signed C arithmetic (the pre-TC behaviour, `ub` mode), `long-compare-overflow` and `int-add-overflow-test` break on all 3 devices.
- Mechanism: `CEmitter.wrapsLikeJava`, which computes in the unsigned type and casts back, and the `java_idiv` helpers.

**Figure:** `figures/03-jls-conformance.svg`

**So what:** C's signed-overflow UB is exploited by the device compilers. Printing wrap-around explicitly is what makes Java integers portable.

**Slide note:** show `0 < x + x` with x = Long.MIN_VALUE: folded to `0 < x` under signed C.
