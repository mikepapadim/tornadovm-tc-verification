# Bug: Metal compare-and-swap could lose an update (fixed in #1461)

**Claim:** MSL has only the weak compare-exchange. The helper called it once and returned the observed value. After a spurious failure, that value equals the expected one, so the caller sees a success although nothing was stored.

**Evidence:**
- Found by code reading.
- The fix retries while the exchange fails and the observed value still equals the expected one.
- The output type-checks with `mslcheck`. There was no Mac, so it has not run on a device.

**So what:** Java's `compareAndSet` is strong. A weak one silently breaks lock-free loops.
