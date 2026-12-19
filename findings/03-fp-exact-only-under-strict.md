# Floating point is Java's only under a strict plan

**Claim:** by default TC lets FMA contract, OpenCL builds with `-cl-fast-relaxed-math`, and Metal builds with fast math. `withStrictFloatingPoint()` restores Java rounding.

**Evidence:** JavaExact cases matching the JVM, out of 19:

| Device | Default | Strict |
|---|---|---|
| CUDA (RTX 4090) | 16 | 18 |
| OpenCL (RTX 4090) | 17 | 18 |

`mul-add-rounding` and `half-mul-add` differ only under the default plan.

**Figure:** `figures/04-conformance-by-mode.svg`

**So what:** "Java-exact" is a property of a plan, not of the compiler. The default trades the last bit for speed, which is the same trade every GPU toolchain makes.

**Slide note:** a 2×2 grid: integers {exact, exact} × FP {default: relaxed, strict: exact}.
