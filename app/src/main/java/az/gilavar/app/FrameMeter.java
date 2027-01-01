package az.gilavar.app;

import java.util.Arrays;

/** Считает кадры: среднее, худший один процент, время процессора и видеочипа. */
final class FrameMeter {
    private final float[] ms = new float[1200], cpu = new float[1200], gpu = new float[1200];
    private int n, g;
    private long last;

    void reset() { n = 0; g = 0; last = 0; }

    void frame(long nanos, float cpuMs, float gpuMs) {
        if (last != 0 && n < ms.length) {
            ms[n] = (nanos - last) / 1e6f;
            cpu[n++] = cpuMs;
            if (gpuMs > 0) gpu[g++] = gpuMs;
        }
        last = nanos;
    }

    int count() { return n; }

    float fps() {
        float s = 0;
        for (int i = 0; i < n; i++) s += ms[i];
        return n == 0 ? 0 : 1000f * n / s;
    }

    /** Кадров в секунду в худшем одном проценте. */
    float low() {
        if (n < 20) return fps();
        float[] a = Arrays.copyOf(ms, n);
        Arrays.sort(a);
        int k = Math.max(1, n / 100);
        float s = 0;
        for (int i = n - k; i < n; i++) s += a[i];
        return 1000f * k / s;
    }

    float cpu() { return mean(cpu, n); }

    float gpu() { return mean(gpu, g); }

    private static float mean(float[] a, int n) {
        float s = 0;
        for (int i = 0; i < n; i++) s += a[i];
        return n == 0 ? 0 : s / n;
    }
}
