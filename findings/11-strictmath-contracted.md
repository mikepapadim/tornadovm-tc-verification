# Bug: StrictMath was not exact under the default plan (fixed in #1463)

**Claim:** TC compiles `StrictMath` from the JDK's FdLibm code, but under the default plan FMA contraction changed the last bits.

**Evidence:** 65,536 inputs on the RTX 4090, counting results that differ from the JVM:

| Function | CUDA | OpenCL |
|---|---|---|
| sin | 355 | 12,927 |
| pow | 17 | 30,992 (47%) |

With the fix, both backends give 0.

**So what:** the program text (`StrictMath`) asks for exact bits, so the compiler now honours that whatever the plan says.
