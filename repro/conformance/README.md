JLS edge-case probe (JavaExact.java), rerun 2026-12-19.
SDK: TornadoVM develop c75eee9e38 + #1452 (divergence check) + #1458, JDK 21, RTX 4090 (CUDA 1:0, OpenCL 0:0), Intel UHD 770 (OpenCL 0:1).
Modes: default plan, withStrictFloatingPoint(), and "ub" (-Dtornado.tc.signed.overflow.undefined=true: signed C arithmetic, the pre-TC behaviour).
Run: tornado --jvm="-Dexact.device=<dev>" -cp classes JavaExact [strict]
