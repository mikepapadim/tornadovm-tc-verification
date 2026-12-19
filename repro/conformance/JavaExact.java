/*
 * JavaExact: JLS edge cases on a device, compared bit for bit with the JVM. One task per case, inputs through arrays (so nothing is a compile-time
 * constant), results as raw bits. Compiles against TornadoVM 7.3 (Graal) and 8.x (TC) alike.
 *
 *   tornado --jvm="-Dexact.device=1:0" -cp <classes> JavaExact [strict]
 * prints CSV: case,mode,device_bits,jvm_bits,match
 */
import uk.ac.manchester.tornado.api.ImmutableTaskGraph;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.DoubleArray;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;
import uk.ac.manchester.tornado.api.types.arrays.LongArray;
import uk.ac.manchester.tornado.api.types.HalfFloat;
import uk.ac.manchester.tornado.api.types.arrays.HalfFloatArray;

import java.util.ArrayList;
import java.util.List;

public class JavaExact {

    static final int N = 1;

    // ---- integer cases: inputs in li/ii, result bits in out
    public static void longCompareOverflow(LongArray x, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Long.compare(0, x.get(i) + x.get(i)));
        }
    }

    public static void intAddOverflowTest(IntArray a, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            int v = a.get(i);
            out.set(i, (v + 1 < v) ? 1 : 0);
        }
    }

    public static void shiftMasked(IntArray a, IntArray s, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, a.get(i) << s.get(i));
        }
    }

    public static void longShiftMasked(LongArray a, IntArray s, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, a.get(i) << s.get(i));
        }
    }

    public static void divMinByMinusOne(IntArray a, IntArray b, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, a.get(i) / b.get(i));
        }
    }

    public static void remMinByMinusOne(LongArray a, LongArray b, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, a.get(i) % b.get(i));
        }
    }

    public static void absMinNegative(IntArray a, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Math.abs(a.get(i)) < 0 ? 1 : 0);
        }
    }

    // ---- conversions
    public static void nanToInt(FloatArray f, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, (int) f.get(i));
        }
    }

    public static void nanToLong(DoubleArray d, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, (long) d.get(i));
        }
    }

    public static void bigFloatToInt(FloatArray f, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, (int) f.get(i));
        }
    }

    // (byte) of a double is d2i (saturating) then i2b: (byte) 1e10 == (byte) Integer.MAX_VALUE == -1
    public static void doubleToByte(DoubleArray d, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, (byte) d.get(i));
        }
    }

    // fuzz seed 100953: abs(min(NaN, NaN)) > -1 is false in Java (NaN compares false)
    public static void absNaNGreater(FloatArray a, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Math.abs(Math.min(a.get(i), a.get(i))) > -1.0f ? 1 : 0);
        }
    }

    // fuzz seed 100045 (Intel UHD): rotateLeft(5, abs(-29)) == 0xA0000000
    public static void rotateByAbs(IntArray x, IntArray a, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Integer.rotateLeft(x.get(i), Math.abs(a.get(i))));
        }
    }

    // ---- floating point
    public static void minSignedZero(FloatArray a, FloatArray b, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Float.floatToRawIntBits(Math.min(a.get(i), b.get(i))));
        }
    }

    public static void maxNaN(FloatArray a, FloatArray b, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Float.floatToRawIntBits(Math.max(a.get(i), b.get(i))));
        }
    }

    public static void selfNotEqual(FloatArray a, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            float v = a.get(i);
            out.set(i, v != v ? 1 : 0);
        }
    }

    public static void rintHalfEven(DoubleArray d, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Double.doubleToRawLongBits(Math.rint(d.get(i))));
        }
    }

    public static void mulAddRounding(FloatArray a, FloatArray b, FloatArray c, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            out.set(i, Float.floatToRawIntBits(a.get(i) * b.get(i) + c.get(i)));
        }
    }

    // x = y = 1 + 2^-10, z = -(1 + 2^-9): Java rounds x*y to 1 + 2^-9, so the sum is 0; a fused
    // half fma keeps the 2^-20 of the exact product.
    public static void halfChain(HalfFloatArray a, HalfFloatArray b, HalfFloatArray c, LongArray out) {
        for (@Parallel int i = 0; i < out.getSize(); i++) {
            HalfFloat x = a.get(i);
            HalfFloat y = b.get(i);
            HalfFloat r = HalfFloat.add(HalfFloat.mult(x, y), c.get(i));
            out.set(i, r.getHalfFloatValue());
        }
    }

    // ---------------------------------------------------------------- driver
    record Case(String name, Object[] args, Runnable jvm, LongArray out, LongArray expected, TaskGraph graph) {
    }

    static LongArray la(long... v) {
        LongArray a = new LongArray(v.length);
        for (int i = 0; i < v.length; i++) {
            a.set(i, v[i]);
        }
        return a;
    }

    static IntArray ia(int... v) {
        IntArray a = new IntArray(v.length);
        for (int i = 0; i < v.length; i++) {
            a.set(i, v[i]);
        }
        return a;
    }

    static FloatArray fa(float... v) {
        FloatArray a = new FloatArray(v.length);
        for (int i = 0; i < v.length; i++) {
            a.set(i, v[i]);
        }
        return a;
    }

    static DoubleArray da(double... v) {
        DoubleArray a = new DoubleArray(v.length);
        for (int i = 0; i < v.length; i++) {
            a.set(i, v[i]);
        }
        return a;
    }

    public static void main(String[] args) {
        boolean strict = args.length > 0 && args[0].equals("strict");
        String device = System.getProperty("exact.device", "");
        List<String[]> rows = new ArrayList<>();

        // Each case: name, the device run, the JVM run on separate output arrays.
        run(rows, strict, device, "long-compare-overflow", tg -> tg.task("t", JavaExact::longCompareOverflow, X0, OUT),
                () -> longCompareOverflow(X0, REF), new Object[] { X0 });
        run(rows, strict, device, "int-add-overflow-test", tg -> tg.task("t", JavaExact::intAddOverflowTest, IMAX, OUT),
                () -> intAddOverflowTest(IMAX, REF), new Object[] { IMAX });
        run(rows, strict, device, "int-shift-33", tg -> tg.task("t", JavaExact::shiftMasked, IONE, S33, OUT),
                () -> shiftMasked(IONE, S33, REF), new Object[] { IONE, S33 });
        run(rows, strict, device, "long-shift-65", tg -> tg.task("t", JavaExact::longShiftMasked, LONE, S65, OUT),
                () -> longShiftMasked(LONE, S65, REF), new Object[] { LONE, S65 });
        run(rows, strict, device, "int-min-div-minus1", tg -> tg.task("t", JavaExact::divMinByMinusOne, IMIN, IM1, OUT),
                () -> divMinByMinusOne(IMIN, IM1, REF), new Object[] { IMIN, IM1 });
        run(rows, strict, device, "long-min-rem-minus1", tg -> tg.task("t", JavaExact::remMinByMinusOne, LMIN, LM1, OUT),
                () -> remMinByMinusOne(LMIN, LM1, REF), new Object[] { LMIN, LM1 });
        run(rows, strict, device, "abs-min-negative", tg -> tg.task("t", JavaExact::absMinNegative, IMIN, OUT),
                () -> absMinNegative(IMIN, REF), new Object[] { IMIN });
        run(rows, strict, device, "nan-to-int", tg -> tg.task("t", JavaExact::nanToInt, FNAN, OUT),
                () -> nanToInt(FNAN, REF), new Object[] { FNAN });
        run(rows, strict, device, "nan-to-long", tg -> tg.task("t", JavaExact::nanToLong, DNAN, OUT),
                () -> nanToLong(DNAN, REF), new Object[] { DNAN });
        run(rows, strict, device, "big-float-to-int", tg -> tg.task("t", JavaExact::bigFloatToInt, FBIG, OUT),
                () -> bigFloatToInt(FBIG, REF), new Object[] { FBIG });
        run(rows, strict, device, "big-double-to-byte", tg -> tg.task("t", JavaExact::doubleToByte, DBIG, OUT),
                () -> doubleToByte(DBIG, REF), new Object[] { DBIG });
        run(rows, strict, device, "abs-nan-greater", tg -> tg.task("t", JavaExact::absNaNGreater, FNAN, OUT),
                () -> absNaNGreater(FNAN, REF), new Object[] { FNAN });
        run(rows, strict, device, "rotate-by-abs", tg -> tg.task("t", JavaExact::rotateByAbs, IFIVE, IM29, OUT),
                () -> rotateByAbs(IFIVE, IM29, REF), new Object[] { IFIVE, IM29 });
        run(rows, strict, device, "min-signed-zero", tg -> tg.task("t", JavaExact::minSignedZero, FPZ, FNZ, OUT),
                () -> minSignedZero(FPZ, FNZ, REF), new Object[] { FPZ, FNZ });
        run(rows, strict, device, "max-nan", tg -> tg.task("t", JavaExact::maxNaN, FNAN, FONE, OUT),
                () -> maxNaN(FNAN, FONE, REF), new Object[] { FNAN, FONE });
        run(rows, strict, device, "nan-self-not-equal", tg -> tg.task("t", JavaExact::selfNotEqual, FNAN, OUT),
                () -> selfNotEqual(FNAN, REF), new Object[] { FNAN });
        run(rows, strict, device, "rint-half-even", tg -> tg.task("t", JavaExact::rintHalfEven, D25, OUT),
                () -> rintHalfEven(D25, REF), new Object[] { D25 });
        run(rows, strict, device, "mul-add-rounding", tg -> tg.task("t", JavaExact::mulAddRounding, FMA_A, FMA_A, FMA_C, OUT),
                () -> mulAddRounding(FMA_A, FMA_A, FMA_C, REF), new Object[] { FMA_A, FMA_C });
        run(rows, strict, device, "half-mul-add", tg -> tg.task("t", JavaExact::halfChain, HA, HB, HC, OUT),
                () -> halfChain(HA, HB, HC, REF), new Object[] { HA, HB, HC });

        System.out.println("case,mode,device_bits,jvm_bits,match");
        for (String[] r : rows) {
            System.out.println(String.join(",", r));
        }
    }

    // inputs (one element each)
    static final LongArray X0 = la(Long.MIN_VALUE);
    static final IntArray IMAX = ia(Integer.MAX_VALUE);
    static final IntArray IONE = ia(1);
    static final IntArray S33 = ia(33);
    static final LongArray LONE = la(1L);
    static final IntArray S65 = ia(65);
    static final IntArray IMIN = ia(Integer.MIN_VALUE);
    static final IntArray IFIVE = ia(5);
    static final IntArray IM29 = ia(-29);
    static final IntArray IM1 = ia(-1);
    static final LongArray LMIN = la(Long.MIN_VALUE);
    static final LongArray LM1 = la(-1L);
    static final FloatArray FNAN = fa(Float.NaN);
    static final DoubleArray DNAN = da(Double.NaN);
    static final FloatArray FBIG = fa(1e20f);
    static final FloatArray FPZ = fa(0.0f);
    static final FloatArray FNZ = fa(-0.0f);
    static final FloatArray FONE = fa(1.0f);
    static final DoubleArray D25 = da(2.5);
    static final DoubleArray DBIG = da(1e10);
    // a*a + c with a = 1 + 2^-12, c = -(1 + 2^-11): exact a*a = 1 + 2^-11 + 2^-24, so the fused
    // result is 2^-24 while the separately rounded product (1 + 2^-11, tie to even) gives 0.
    static final FloatArray FMA_A = fa(1.0f + 0x1p-12f);
    static final FloatArray FMA_C = fa(-(1.0f + 0x1p-11f));
    static final HalfFloatArray HA = halves(new HalfFloat(1.0009765625f));
    static final HalfFloatArray HB = halves(new HalfFloat(1.0009765625f));
    static final HalfFloatArray HC = halves(new HalfFloat(-1.001953125f));
    static final LongArray OUT = new LongArray(N);
    static final LongArray REF = new LongArray(N);

    static HalfFloatArray halves(HalfFloat v) {
        HalfFloatArray a = new HalfFloatArray(1);
        a.set(0, v);
        return a;
    }

    interface Builder {
        TaskGraph build(TaskGraph tg);
    }

    static int graphId = 0;

    static void run(List<String[]> rows, boolean strict, String device, String name, Builder b, Runnable jvm, Object[] inputs) {
        REF.set(0, 0);
        OUT.set(0, -12345);
        jvm.run();
        long ref = REF.get(0);
        String dev;
        try {
            String g = "g" + (graphId++);
            if (!device.isEmpty()) {
                System.setProperty(g + ".t.device", device);
            }
            TaskGraph tg = new TaskGraph(g).transferToDevice(DataTransferMode.EVERY_EXECUTION, inputs);
            tg = b.build(tg).transferToHost(DataTransferMode.EVERY_EXECUTION, OUT);
            ImmutableTaskGraph itg = tg.snapshot();
            try (TornadoExecutionPlan plan = new TornadoExecutionPlan(itg)) {
                if (strict) {
                    plan.withStrictFloatingPoint();
                }
                plan.execute();
            }
            dev = Long.toString(OUT.get(0));
        } catch (Throwable t) {
            dev = "ERROR:" + t.getClass().getSimpleName();
        }
        rows.add(new String[] { name, strict ? "strict" : "default", dev, Long.toString(ref), Boolean.toString(dev.equals(Long.toString(ref))) });
    }
}
