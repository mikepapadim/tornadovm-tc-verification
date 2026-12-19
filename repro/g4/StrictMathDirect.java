import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.DoubleArray;

/** G4: StrictMath called directly, default plan (fma on) vs strict plan, compared bit for bit with the JVM. */
public class StrictMathDirect {
    public static void kernel(DoubleArray a, DoubleArray out) {
        for (@Parallel int i = 0; i < a.getSize(); i++) {
            double x = a.get(i);
            out.set(4 * i, StrictMath.sin(x));
            out.set(4 * i + 1, StrictMath.exp(x));
            out.set(4 * i + 2, StrictMath.pow(x, 1.37));
            out.set(4 * i + 3, StrictMath.atan2(x, 0.3));
        }
    }

    public static void main(String[] args) throws Exception {
        int n = 1 << 16;
        DoubleArray a = new DoubleArray(n);
        java.util.Random r = new java.util.Random(42);
        for (int i = 0; i < n; i++) a.set(i, (r.nextDouble() - 0.3) * 40);
        DoubleArray out = new DoubleArray(4 * n), expected = new DoubleArray(4 * n);
        boolean strict = args.length > 0 && args[0].equals("strict");
        TaskGraph g = new TaskGraph("s0").transferToDevice(DataTransferMode.EVERY_EXECUTION, a)
                .task("t0", StrictMathDirect::kernel, a, out).transferToHost(DataTransferMode.EVERY_EXECUTION, out);
        try (var plan = new TornadoExecutionPlan(g.snapshot())) {
            if (strict) plan.withStrictFloatingPoint();
            plan.execute();
        }
        kernel(a, expected);
        int[] bad = new int[4];
        String[] names = { "sin", "exp", "pow", "atan2" };
        String first = null;
        for (int i = 0; i < 4 * n; i++) {
            if (Double.doubleToRawLongBits(out.get(i)) != Double.doubleToRawLongBits(expected.get(i))) {
                bad[i % 4]++;
                if (first == null) first = names[i % 4] + "(" + a.get(i / 4) + "): jvm " + expected.get(i) + " device " + out.get(i);
            }
        }
        System.out.printf("%s: mismatches sin=%d exp=%d pow=%d atan2=%d of %d each%s%n", strict ? "strict" : "default", bad[0], bad[1], bad[2], bad[3], n,
                first == null ? "" : "; first " + first);
    }
}
