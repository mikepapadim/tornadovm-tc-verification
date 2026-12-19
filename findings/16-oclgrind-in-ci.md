# A simulated GPU in the no-GPU CI

**Claim:** Oclgrind, an OpenCL device simulated on the CPU, runs TC's OpenCL output on GitHub-hosted runners. It checks the results against the JVM and catches out-of-bounds accesses, races and uninitialised reads.

**Evidence:** #1470. On GitHub: selftest 14/14, fuzz phase 3 100/100, 0 diagnostics.

Making it work exposed five bugs, each now a PR:
- the runtime dropped devices that report several device types (#1467);
- OpenCL NaN→int relied on the driver to give 0 (#1468);
- the selftest's IR kernels ran with unset hidden arguments (#1469);
- test kernels raced: 1000 → 0 reports (#1472);
- kernels read write-only buffers: 1000 → 0 reports (#1473).

**So what:** bugs that GPUs silently tolerate now fail CI before they reach a GPU.
