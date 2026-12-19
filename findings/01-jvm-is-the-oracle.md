# The JVM is the oracle

**Claim:** every strong correctness check on TC compares against the JVM: the same bits Java computes.

**Evidence:**
- JvmEquivalenceTest runs the JVM against the TC-SSA interpreter: 471 kernels and 9,701 runs from tornado-unittests, plus 188 kernels and 3,013 runs from an external NN library, with 0 mismatches (#1459).
- PassEquivalence uses the interpreter as a stand-in for the JVM between passes (#1454).
- Device tests and the JavaExact probe compare the GPU's bits with the JVM's.

**Figure:** `figures/02-defence-layers.svg`

**So what:** Java gives a compiler something C does not have: an executable specification on the same machine. TC uses it at three levels: the IR, between passes, and on the device.

**Slide note:** "Correct" = same bits as `java`. Draw: Java method, then JVM | interpreter(IR) | GPU, all compared.
