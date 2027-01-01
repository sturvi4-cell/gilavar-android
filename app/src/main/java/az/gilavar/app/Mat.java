package az.gilavar.app;

/** Матрицы 4x4 по столбцам: элемент (строка r, столбец c) лежит в m[c * 4 + r]. */
final class Mat {
    private Mat() {}

    static double[] identity() {
        return new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    static double[] mul(double[] a, double[] b) {
        double[] o = new double[16];
        for (int c = 0; c < 4; c++)
            for (int r = 0; r < 4; r++) {
                double s = 0;
                for (int k = 0; k < 4; k++) s += a[k * 4 + r] * b[c * 4 + k];
                o[c * 4 + r] = s;
            }
        return o;
    }

    static double[] apply(double[] m, double x, double y, double z, double w) {
        double[] o = new double[4];
        for (int r = 0; r < 4; r++) o[r] = m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r] * w;
        return o;
    }

    /** Обратная для поворота со сдвигом (масштаба в сцене нет, отражение допустимо). */
    static double[] rigidInverse(double[] m) {
        double[] o = identity();
        for (int c = 0; c < 3; c++) for (int r = 0; r < 3; r++) o[c * 4 + r] = m[r * 4 + c];
        for (int r = 0; r < 3; r++) o[12 + r] = -(o[r] * m[12] + o[4 + r] * m[13] + o[8 + r] * m[14]);
        return o;
    }

    /** Поворот вокруг вертикали на угол в градусах, ось проходит через точку (px, pz). */
    static double[] yawAround(double degrees, double px, double pz) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        double[] o = identity();
        o[0] = c; o[2] = -s; o[8] = s; o[10] = c;
        o[12] = px - (c * px + s * pz);
        o[14] = pz - (-s * px + c * pz);
        return o;
    }

    /** Матрица «камера в мире»: смотрит из eye в at. */
    static double[] lookAt(double[] eye, double[] at) {
        double[] z = normalize(eye[0] - at[0], eye[1] - at[1], eye[2] - at[2]);
        double[] x = normalize(z[2], 0, -z[0]);
        double[] y = {z[1] * x[2] - z[2] * x[1], z[2] * x[0] - z[0] * x[2], z[0] * x[1] - z[1] * x[0]};
        return new double[] {x[0], x[1], x[2], 0, y[0], y[1], y[2], 0, z[0], z[1], z[2], 0, eye[0], eye[1], eye[2], 1};
    }

    static double[] normalize(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return l < 1e-12 ? new double[] {0, 0, 1} : new double[] {x / l, y / l, z / l};
    }

    static float[] toFloat(double[] m) {
        float[] o = new float[16];
        for (int i = 0; i < 16; i++) o[i] = (float) m[i];
        return o;
    }

    static double smooth(double a, double b, double x) {
        double q = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return q * q * (3 - 2 * q);
    }
}
