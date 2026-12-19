# JLS / JVMS → TC implementation map (pinned: develop c75eee9e38 + Rattle stack 9ca44a12f9)

Paths relative to `tornado-compiler/`. Abbreviations:
- **Tr**: `tc-frontend/.../Translator.java`
- **Bi**: `.../Bindings.java`
- **Fe**: `.../Frontend.java`
- **Ca**: `tc-opt/.../Canonicalizer.java`
- **CE**: `tc-codegen/.../CEmitter.java`
- **He**: `.../Helpers.java`
- **In**: `.../Intrinsics.java`
- **TcC**: `tc-runtime/.../TcCompiler.java`

The emitted dialects are CUDA C (to NVRTC), HIP, OpenCL C and MSL. `CDialect` is a sealed interface permitting CudaDialect, OpenClDialect, MetalDialect and HipDialect (`CDialect.java:37`). There is no SPIR-V or direct PTX emission.

## Flags that relax semantics

| Flag | Default | Effect |
|---|---|---|
| `tornado.enable.fma` (TcFlags:30) | true | Enables the fma-remat pass (TcC:548). No `FP_CONTRACT OFF`, and no `__fmul_rn`. |
| `tornado.enable.math.optimizations` (TcFlags:36) | true | `1/sqrt → rsqrt` (TcC:625). Was not turned off by strict; fixed in #1460. |
| `tornado.opencl.compiler.flags` | `-cl-mad-enable -cl-fast-relaxed-math -w` | A strict plan strips them and adds `-cl-fp32-correctly-rounded-divide-sqrt` (TornadoTaskGraph.java:547-564). |
| Metal | fast math | `METAL_COMPILE_STRICT` under strict (MetalContext.java:160-167). |
| `tornado.cuda.compile.profile` | default | `fast` adds `--use_fast_math`; `repro` adds `--fmad=false`. |
| `tornado.tc.signed.overflow.undefined` | false | Prints plain signed C arithmetic. |
| `tornado.tc.java.math` | false | FdLibm for 15 functions; implies strict. |
| `tornado.tc.native.half` | true | Half `+ - *` in native half (exact). |

## Integers

| Area | JLS / JVMS | Implementation | Test evidence | Status |
|---|---|---|---|---|
| wrap `+ - *` | 15.17.1, 15.18.2 | CE:1576-1588 (unsigned, then cast back); `nsw` printed plain (NoWrapInference) | Interp/integers.tcir; java-folding.tcir; selftest java/integers; TestFuzzRegressions.testWrappingArithmetic | conformant |
| `-MIN`, `abs(MIN)` | 15.15.4 | CE:1466-1468; In:190-191,289-290 | testSignBitNegate, testAbsOfMinValue | conformant |
| idiv/irem, MIN/-1 | 15.17.2-3 | CE:1552-1567, java_idiv helpers He:81-99 (CUDA), He:1015-1034 (OpenCL), He:1095-1114 (Metal); fold Ca:306-316 | division.tcir ×4; testIntMinDivChain | conformant |
| division by zero | 15.17.2 (throws) | undefined in kernels; fold skipped (Ca:325-327); guarded in device functions with `--errors` (Tr:1411-1414) | interpreter traps; tests skip such inputs | deviation by design |
| shifts | 15.19 | CE:1591-1597, CE:1535-1543; Tr:1429-1432 | OpenCL/java-semantics.tcir; testShiftBy31 | conformant |
| narrowing / char | 5.1.2-3 | Tr:1449-1451, Tr:950-953, CE:1678 | Java/widening.tcir; TestZeroExtend | conformant |
| lcmp, unsigned idioms | JVMS | Tr:1457-1466; Ca:385-415 | float-compare.tcir; compare-unsigned.tcir | conformant |

## Floating point

| Area | JLS / JVMS | Implementation | Test evidence | Status |
|---|---|---|---|---|
| strict rounding | 15.4 | CUDA `__fmul_rn` (CE:1514-1520, CudaDialect:261); OpenCL `FP_CONTRACT OFF` (OpenClDialect:221); Metal/HIP `fp contract(off)` | strict-no-contract.tcir; testStrictFloatingPoint* | default: deviation by design; strict: conformant |
| `contract` attribute | — | declared (Attribute.java:50) but never read | — | clarified in #1464 |
| `x/2^k` | exact | Ca:242-258 | fdiv-pow2.tcir | conformant |
| identities | 15.18 (−0.0) | Ca:213-231 | identities.tcir | conformant |
| folding equals the JVM | — | Ca:272-297 | java-folding.tcir | conformant |
| FloatNarrowing | Figueroa | FloatNarrowing.java; OpenCL div/sqrt excluded (TcC:634) | lit | conformant |
| `/` and `sqrt` accuracy | IEEE | OpenCL default 2.5/3 ulp; Metal fast math | selftest 1e-6 tolerance on OpenCL | default: deviation |
| rsqrt | — | MathPeepholes | rsqrt.tcir | **G2: fixed in #1460** |
| denormals | IEEE | not controlled | ieee-edges skips flushing devices | deviation |
| fcmp | JVMS | Tr:630-637, Tr:1804-1813 | float-compare.tcir | conformant in IR |
| NaN compare in C | IEEE | CE:1624-1668; Metal isnan, OpenCL plain | TestMath skipped OpenCL | **G1: hardened in #1462** |
| f2i.sat | 5.1.3 | Tr:1445; CE:1679-1693; CudaDialect:170-178 | Interp/floats.tcir; selftest; testNaNAndInfinityToInteger | conformant |
| NaN payload | 4.2.3 | bitcast (Bi:480-483); no fold (Ca:344-353) | nan-bitcast*.tcir; testNanConstantsKeepTheirBits | conformant |
| min/max | API | He:101-122, He:1037-1060 | selftest min-max; TestMath | conformant |
| frem | 15.17.3 | fmod (CE:1529-1530) | float-remainder.tcir ×4; testFloatRemainder | conformant |
| floor/ceil/rint | exact | Bi:501-504 | EXACT_MATH in JvmEquivalence | conformant |
| `Math.*` transcendental | 1-2 ulp | device library (Bi:497-527); `--java-math` uses FdLibm (Bi:546-548) | README bit-identical on 1M inputs; TestMath uses tolerances | conformant-ish |
| `StrictMath.*` direct | bit-exact | FdLibm (Fe:474-480), but **not strict under the default plan** | — | **G4: fixed in #1463** |
| half | HalfFloat | Bi:470-478; NativeHalf | selftest fp16; TestHalfFloats | conformant |

## Memory, exceptions, objects

| Area | JLS / JVMS | Implementation | Status |
|---|---|---|---|
| bounds | 15.10.4 | none (AbiLowering:377-392) | deviation by design |
| null | 15.12.4.4 | E1002 (Tr:643-658) | refused |
| `new T[n]` zero | 15.10.2 | private memory zero-filled; local memory undefined | conformant (local memory by design) |
| aliasing | allowed | `restrict` only when proven disjoint at launch (TcArguments:215-241) | conformant (doc fixed in the #1453 commit) |
| JMM / volatile | 17 | not modelled; monitors refused (E1002) | deviation by design |
| atomics | seq-cst | relaxed; Metal CAS weak (He:1133-1142) | **G3: fixed in #1461** |
| `@Reduce` floating point | sequential | tree | deviation by design |
| try/catch, throw | 14.18, 14.20 | E1001/E1011/E3506 → host fallback (TcHook:657-659) | refused |
| assert | 14.10 | disabled (Tr:299-305) | as JVM `-da` |
| checkcast | CCE | no-op (Tr:816-817) | deviation |
| virtual calls | 15.12.4 | exact class required (TcArguments:107-112) | conformant where accepted |
| recursion | allowed | E1009 | refused |
