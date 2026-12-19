# Java's array bounds checks, opt-in

**Claim:** with `-Dtornado.tc.bounds.check=true`, an index outside an array makes the task throw `ArrayIndexOutOfBoundsException` with the JVM's message. Without the flag the access is undefined.

**Evidence:** #1466.
- `TestBoundsChecks` passes 6/6 on CUDA, NVIDIA OpenCL and Intel UHD.
- The full quickPass with checks on: only the 3 tests that fail on develop fail.
- No check is emitted where a dominating `i < length` guard on the same array proves the index in range.

**Limits:**
- only arrays passed to the kernel are checked;
- an out-of-bounds access under CUDA graphs is skipped but not reported.
