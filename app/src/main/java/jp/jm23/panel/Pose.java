package jp.jm23.panel;

/** Orthographic view from the right rear. X = right, Y = up, Z = forward.
 * Local roll (positive right down), then pitch (positive nose up). */
final class Pose {
    private static final double YAW = Math.toRadians(29), ELEV = Math.toRadians(10);
    private static final double C = Math.cos(YAW), S = Math.sin(YAW);
    private static final double H = Math.cos(ELEV), V = Math.sin(ELEV);
    private double cr, sr, cp, sp;
    void set(double roll, double pitch) {
        cr = Math.cos(Math.toRadians(roll));
        sr = Math.sin(Math.toRadians(roll));
        cp = Math.cos(Math.toRadians(pitch));
        sp = Math.sin(Math.toRadians(pitch));
    }
    void project(double x, double y, double z, float[] p) {
        double u = x*cr + y*sr, v = y*cr - x*sr;
        double height = v*cp + z*sp, forward = z*cp - v*sp;
        double near = u*S - forward*C;
        p[0] = (float)(u*C + forward*S);
        p[1] = (float)(near*V - height*H);
        p[2] = (float)(near*H + height*V);
    }
}
