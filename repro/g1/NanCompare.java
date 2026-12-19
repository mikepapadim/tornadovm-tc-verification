import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** G1: NaN-sensitive float comparisons, device vs JVM, default plan and strict plan. */
public class NanCompare {
    public static void kernel(FloatArray a, FloatArray b, FloatArray d, IntArray out) {
        for (@Parallel int i = 0; i < a.getSize(); i++) {
            float x = a.get(i);
            float y = b.get(i);
            float z = d.get(i);
            int r = 0;
            if (Float.isNaN(x)) r |= 1;
            if (!(x >= y)) r |= 2;           // fcmp.ult
            if (x != y) r |= 4;              // fcmp.une
            if (Float.isNaN(z)) r |= 8;
            if (Math.signum(x) != Math.signum(x)) r |= 16;
            if (x == x) r |= 32;             // fcmp.oeq self
            out.set(i, r);
        }
    }

    public static void main(String[] args) throws Exception {
        float[] xs = { Float.NaN, 1f, -1f, Float.NaN, 0f, Float.intBitsToFloat(0x7fa00001), Float.POSITIVE_INFINITY, 2f };
        float[] ys = { 1f, Float.NaN, -1f, Float.NaN, -0f, 3f, Float.POSITIVE_INFINITY, 2f };
        float[] zs = { Float.NaN, 1, 2, Float.NaN, 0, Float.intBitsToFloat(0x7f800001), Float.POSITIVE_INFINITY, -3 };
        FloatArray a = FloatArray.fromArray(xs), b = FloatArray.fromArray(ys);
        FloatArray d = FloatArray.fromArray(zs);
        boolean strict = args.length > 0 && args[0].equals("strict");
        IntArray out = new IntArray(xs.length), expected = new IntArray(xs.length);
        TaskGraph g = new TaskGraph("s0").transferToDevice(DataTransferMode.EVERY_EXECUTION, a, b, d)
                .task("t0", NanCompare::kernel, a, b, d, out).transferToHost(DataTransferMode.EVERY_EXECUTION, out);
        try (var plan = new TornadoExecutionPlan(g.snapshot())) {
            if (strict) plan.withStrictFloatingPoint();
            plan.execute();
        }
        kernel(a, b, d, expected);
        int bad = 0;
        for (int i = 0; i < xs.length; i++) {
            boolean ok = out.get(i) == expected.get(i);
            if (!ok) bad++;
            System.out.printf("%s i=%d x=%s y=%s z=%s jvm=%s device=%s%n", ok ? "ok  " : "BAD ", i, xs[i], ys[i], zs[i],
                    Integer.toBinaryString(expected.get(i)), Integer.toBinaryString(out.get(i)));
        }
        System.out.println((strict ? "strict" : "default") + ": " + bad + " mismatches");
    }
}
