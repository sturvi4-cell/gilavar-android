package az.gilavar.app;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Запись движения. Каждая сетка хранит несколько «форм», а здесь лежат их веса по кадрам:
 * процессор смешивает веса, видеочип складывает формы. Ткань и волосы просчитаны заранее.
 */
final class Motion {
    static final int TURN = 0, IDLE = 1;
    /** Кадры, между которыми она поворачивается у зеркала. */
    private static final float TURN_FROM = 8, TURN_TO = 140, FADE = 9;
    static final int MAX_SHAPES = 40;

    final int fps, clips, frames;
    private final float[] yaw, head;
    final float pivotX, pivotZ;
    private final Map<String, Track> tracks = new HashMap<>();

    private float idleFrame, turnFrame = -1;
    private final float[] weights = new float[MAX_SHAPES];

    static final class Track {
        final int shapes;
        final float[] w;
        Track(int shapes, float[] w) { this.shapes = shapes; this.w = w; }
    }

    Motion(ByteBuffer b) {
        b.position(4);
        fps = b.getInt();
        clips = b.getInt();
        frames = b.getInt();
        int n = b.getInt();
        yaw = floats(b, clips * frames);
        head = floats(b, clips * frames * 12);
        float[] pivot = floats(b, 3);
        pivotX = pivot[0];
        pivotZ = pivot[2];
        byte[] name = new byte[16];
        for (int i = 0; i < n; i++) {
            b.get(name);
            int shapes = b.getInt();
            tracks.put(new String(name, StandardCharsets.US_ASCII).trim(), new Track(shapes, floats(b, clips * frames * shapes)));
        }
    }

    private static float[] floats(ByteBuffer b, int n) {
        float[] a = new float[n];
        b.asFloatBuffer().get(a);
        b.position(b.position() + n * 4);
        return a;
    }

    int shapes(String track) { return tracks.get(track).shapes; }

    void turn() { if (turnFrame < 0) turnFrame = TURN_FROM; }

    boolean turning() { return turnFrame >= 0; }

    void advance(double seconds) {
        idleFrame = (float) ((idleFrame + seconds * fps) % frames);
        if (turnFrame >= 0) {
            turnFrame += (float) (seconds * fps);
            if (turnFrame >= TURN_TO) turnFrame = -1;
        }
    }

    /** Насколько сейчас видна запись поворота: 0 спокойно стоит, 1 поворачивается. */
    private float turnShare() {
        if (turnFrame < 0) return 0;
        return (float) (Mat.smooth(0, FADE, turnFrame - TURN_FROM) * (1 - Mat.smooth(TURN_TO - 3 * FADE, TURN_TO, turnFrame)));
    }

    private float sample(float[] a, int stride, int j, int clip, float frame) {
        int f0 = (int) frame % frames, f1 = (f0 + 1) % frames;
        float t = frame - (int) frame;
        int base = clip * frames;
        return a[(base + f0) * stride + j] * (1 - t) + a[(base + f1) * stride + j] * t;
    }

    private float blend(float[] a, int stride, int j) {
        float s = turnShare();
        float v = s < 1 ? sample(a, stride, j, IDLE, idleFrame) * (1 - s) : 0;
        return s > 0 ? v + sample(a, stride, j, TURN, turnFrame) * s : v;
    }

    float[] weights(String track) {
        Track t = tracks.get(track);
        for (int j = 0; j < t.shapes; j++) weights[j] = blend(t.w, t.shapes, j);
        return weights;
    }

    /** Где стоит вся фигура. */
    double[] body() { return Mat.yawAround(blend(yaw, 1, 0), pivotX, pivotZ); }

    /** Голова относительно фигуры: поворот и сдвиг. */
    double[] headLocal() {
        double[] m = Mat.identity();
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) m[c * 4 + r] = blend(head, 12, r * 3 + c);
            m[12 + r] = blend(head, 12, 9 + r);
        }
        double[] x = Mat.normalize(m[0], m[1], m[2]);
        double d = x[0] * m[4] + x[1] * m[5] + x[2] * m[6];
        double[] y = Mat.normalize(m[4] - x[0] * d, m[5] - x[1] * d, m[6] - x[2] * d);
        double[] z = {x[1] * y[2] - x[2] * y[1], x[2] * y[0] - x[0] * y[2], x[0] * y[1] - x[1] * y[0]};
        for (int r = 0; r < 3; r++) { m[r] = x[r]; m[4 + r] = y[r]; m[8 + r] = z[r]; }
        return m;
    }
}
