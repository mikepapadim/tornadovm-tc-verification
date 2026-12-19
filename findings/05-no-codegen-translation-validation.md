# Nothing checks that the emitted C means what the IR meant

**Claim:** after structuring, the only evidence is lit text (FileCheck), device compilers that merely compile the output (skipped in the no-GPU CI), and GPU test runs.

**Evidence:**
- 81 tc-codegen lit files with 4,122 CHECK lines.
- Device-compiler RUN lines are skipped when the tool is absent (`LitTest.java:41-85`), and the hosted CI has none of the tools.

**Figure:** `figures/01-pipeline-coverage.svg` (the emit and device-compiler rows)

**So what:** this is the largest unchecked part of the trust base. Codegen and driver bugs are found only by running on GPUs.

**Slide note:** possible remedies: a TC-S interpreter, or compiling the emitted C on the CPU and comparing it with the interpreter.
