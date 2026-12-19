# CI does not run the sharpest device tools

**Claim:** none of these runs in any GitHub workflow:
- tornado-selftest (20 bit-exact checks);
- tornado-fuzz (phase 3 against the JVM);
- the compute-sanitizer script;
- the JavaExact probe.

`TestTcDynamicShapes` was not registered either; #1464 registers it.

**Evidence:** `data/ci_checks.csv`: no workflow mentions selftest or tornado-fuzz.

**So what:** the vendor and floating-point class of bug is caught by exactly these tools (fuzz found the ptxas NaN fold and the Intel abs bug).

**Slide note:** this is cheap to fix. Add 3 jobs to the GPU CI.
