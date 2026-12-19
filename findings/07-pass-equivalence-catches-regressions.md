# Per-pass equivalence catches real past bugs with no GPU

**Claim:** interpreting the IR before and after each pass, and comparing bit for bit, catches the historic bugs TC-2 (unroll wrap) and TC-9 (NaN bitcast fold) when their fixes are reverted.

**Evidence:**
- TC-2: `pass 'unroll' changed what @intWraps computes (TC-E9004): thread 0 returned 10 before and 2 after`.
- TC-9: the i32→f32→i32 round trip gives 2139095041 against 2143289345.
- The corpus is 218 functions and about 700 inputs, with 0 mismatches today (#1454).

**So what:** two bugs originally found on an A100 are now caught in the no-GPU CI job.

**Slide note:** show the one-line TC-E9004 message.
