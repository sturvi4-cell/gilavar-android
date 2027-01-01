package az.gilavar.app;

import java.util.Locale;

/** Замер: по шесть секунд на каждый уровень картинки, героиня все время поворачивается. */
final class Benchmark {
    private static final double WARM = 1.5, LENGTH = 6;
    private final StringBuilder report = new StringBuilder();
    private final FrameMeter meter = new FrameMeter();
    private int level = -1;
    private double time;
    private Quality best = Quality.LIGHT;

    Quality start() {
        level = 0;
        time = 0;
        meter.reset();
        return Quality.values()[0];
    }

    boolean running() { return level >= 0; }

    /** @return новый уровень, если пора переключиться, иначе null */
    Quality frame(double seconds, boolean drawn, long nanos, float cpuMs, float gpuMs) {
        double before = time;
        time += seconds;
        if (before < WARM) {
            if (time >= WARM) meter.reset();
            return null;
        }
        if (drawn) meter.frame(nanos, cpuMs, gpuMs);
        if (time < WARM + LENGTH) return null;
        Quality q = Quality.values()[level];
        report.append(String.format(Locale.ROOT, "%s: %.0f кадров/с, худшие %.0f, процессор %.1f мс, видеочип %s%n",
                q.title, meter.fps(), meter.low(), meter.cpu(), meter.gpu() > 0 ? String.format(Locale.ROOT, "%.1f мс", meter.gpu()) : "не сообщил"));
        if (meter.fps() > 54 && meter.low() > 35) best = q;
        level++;
        time = 0;
        if (level == Quality.values().length) {
            level = -1;
            return best;
        }
        meter.reset();
        return Quality.values()[level];
    }

    String title() { return level < 0 ? "" : "Замер: " + Quality.values()[level].title; }

    String report() { return report.toString().trim(); }

    Quality best() { return best; }
}
