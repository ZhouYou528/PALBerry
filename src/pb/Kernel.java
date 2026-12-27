package pb;

public final class Kernel {
    public static int javaRun(int x, int n) {
        while (n-- > 0) {
            x ^= x << 13;
            x ^= x >>> 17;
            x ^= x << 5;
            x += 0x79b9;
        }
        return x;
    }
    public static int translatedRun(int x, int n) {
        return Cibyl.start(256, x, n, 0, 0);
    }
    private Kernel() {}
}
