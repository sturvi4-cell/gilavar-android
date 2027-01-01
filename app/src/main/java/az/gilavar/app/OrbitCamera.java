package az.gilavar.app;

/** Камера примерочной: от полного роста до портрета, с мягкой доводкой. */
final class OrbitCamera {
    private static final double[] FULL_EYE = {-.12, 1.40, 3.45}, FULL_AT = {.05, .97, 0};
    private static final double[] FACE_EYE = {.16, 1.70, 1.45}, FACE_AT = {-.03, 1.672, 0};
    private static final double FULL_MM = 41, FACE_MM = 84;

    private double yaw, pitch, zoom, yawTo, pitchTo, zoomTo;
    final double[] eye = new double[3], at = new double[3];
    double focalLength = FULL_MM;

    void drag(double dx, double dy) {
        yawTo = clamp(yawTo - dx * 60, -32, 32);
        pitchTo = clamp(pitchTo + dy * 25, -6, 9);
    }

    void pinch(double factor) { zoomTo = clamp(zoomTo + Math.log(factor) * .9, 0, 1); }

    void toggleFace() { zoomTo = zoomTo > .5 ? 0 : 1; yawTo = 0; pitchTo = 0; }

    boolean close() { return zoomTo > .5; }

    void update(double seconds) {
        double k = 1 - Math.exp(-seconds * 7);
        yaw += (yawTo - yaw) * k;
        pitch += (pitchTo - pitch) * k;
        zoom += (zoomTo - zoom) * k;
        double z = zoom * zoom * (3 - 2 * zoom);
        double[] e = new double[3];
        for (int i = 0; i < 3; i++) {
            at[i] = FULL_AT[i] + (FACE_AT[i] - FULL_AT[i]) * z;
            e[i] = FULL_EYE[i] + (FACE_EYE[i] - FULL_EYE[i]) * z - at[i];
        }
        double a = Math.toRadians(yaw), r = Math.hypot(e[0], e[2]);
        double base = Math.atan2(e[0], e[2]) + a, up = Math.atan2(e[1], r) + Math.toRadians(pitch), len = Math.hypot(r, e[1]);
        eye[0] = at[0] + len * Math.cos(up) * Math.sin(base);
        eye[1] = at[1] + len * Math.sin(up);
        eye[2] = at[2] + len * Math.cos(up) * Math.cos(base);
        focalLength = FULL_MM + (FACE_MM - FULL_MM) * z;
    }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
}
