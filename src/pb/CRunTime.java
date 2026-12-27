package pb;

/** Minimal word array for the isolated C probe's stack. No system calls. */
public final class CRunTime {
    public static int[] memory = new int[64];
    public static int saved_v1;
    private CRunTime() {}
}
