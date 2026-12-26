package com.degenake.client;

/** Pose math with no Minecraft dependencies. Model space: pixels, y up, front is -z. */
public final class Rig {
    public static final String[] PARTS = {"torso", "head", "eyes", "jaw",
            "armR", "foreR", "legR", "shinR", "armL", "foreL", "legL", "shinL"};
    public static final int WALK = 0, STALK = 1, RUN = 2, CRAWL = 3, ATTACK = 4, KINDS = 5;
    private static final int SIZE = 9 + 2 * 14;

    /** Weighted mix of poses. Returns a row-major 3x4 matrix for every entry of PARTS. */
    public static float[][] build(float[] weight, float dist, float speed, float age, float attackFrame,
                                  float wall, float headLook) {
        float[] p = new float[SIZE];
        float total = 0;
        for (int k = 0; k < KINDS; k++) total += weight[k];
        for (int k = 0; k < KINDS; k++) {
            if (weight[k] < 0.001F) continue;
            float[] q = pose(k, dist, speed, age, attackFrame);
            for (int i = 0; i < SIZE; i++) p[i] += q[i] * weight[k] / total;
        }
        p[6] += headLook * (1 - weight[CRAWL] / total);
        return solve(p, wall);
    }

    /** foot or hand cycle: {distance moved back, lift 0..1} */
    private static double[] step(double u, double duty, double stride) {
        u -= Math.floor(u);
        if (u < duty) return new double[]{stride * u / duty, 0};
        double k = (u - duty) / (1 - duty);
        return new double[]{stride * (1 - k * k * (3 - 2 * k)), Math.sin(Math.PI * k)};
    }

    private static void set(float[] p, int at, double... v) {
        for (int i = 0; i < v.length; i++) p[at + i] = (float) v[i];
    }

    private static float[] pose(int kind, double dist, double speed, double age, double frame) {
        float[] p = new float[SIZE];
        double breathe = Math.sin(age * 0.09);
        double move = Math.min(1, speed / 0.6);            // speed is in pixels per tick
        for (int side = 0; side < 2; side++) {
            double sd = side == 0 ? -1 : 1;
            double shift = side == 0 ? 0 : 0.5;
            int a = 9 + side * 14;
            if (kind == WALK) {
                double u = dist / 18.5, ph = 2 * Math.PI * u;
                double[] f = step(u + shift, 0.65, 12);
                set(p, 0, 21.2 + 0.35 * Math.sin(2 * ph) * move + 0.25 * breathe, 0,
                        -10 + breathe, 5 * Math.sin(ph) * move, 2 * Math.sin(ph) * move,
                        2 + breathe, 0, 7 * Math.sin(age * 0.031), -3 - 3 * breathe);
                set(p, a, sd * 2.6, -23, -3 + 3.5 * Math.sin(ph + shift * 2 * Math.PI) * move,
                        sd * 0.3, 0, 1, 8,
                        sd * 3.9, 3 + 2.6 * f[1] * move, (1 - move) + (-6 + f[0]) * move,
                        sd * 0.1, 0, -1, -20 * f[1] * move);
            } else if (kind == STALK) {
                double u = dist / 22.6, ph = 2 * Math.PI * u;
                double[] f = step(u + shift, 0.62, 14);
                set(p, 0, 17.5 + 0.35 * Math.sin(2 * ph), 0, -40, 3 * Math.sin(ph), 2 * Math.sin(ph),
                        -4, 0, 10 * Math.sin(age * 0.02), 11);
                set(p, a, sd * 2.5, -9, -13 + 2 * Math.sin(ph + shift * 2 * Math.PI),
                        sd * 0.9, -0.2, 0.7, 35,
                        sd * 4.6, 3 + 7.5 * f[1], -7 + f[0],
                        sd * 0.3, 0, -1, -48 * f[1]);
            } else if (kind == RUN) {
                double u = dist / 44.0, ph = 2 * Math.PI * u;
                double[] f = step(u + shift, 0.4, 20);
                set(p, 0, 20.5 + 0.7 * Math.sin(2 * ph - 1.2), 0, -27 + 2 * Math.sin(2 * ph - 1.1),
                        5 * Math.sin(ph - 0.5), 2 * Math.sin(ph - 0.9),
                        -2 - 2 * Math.sin(2 * ph - 1.8), -4 * Math.sin(ph - 0.8), 3 * Math.sin(ph - 1.4),
                        -16 - 3 * Math.sin(2 * ph - 2.6));
                if (side == 0) {                            // this arm reaches for the victim
                    set(p, a, 1.5, 2 + Math.sin(2 * ph - 1.9), -23, -1, -0.2, 0.3, 95);
                } else {                                    // this one just hangs and sways
                    set(p, a, 3, -22, -1 + 4 * Math.sin(ph - 1), 0.4, 0, 1, 22);
                }
                set(p, a + 7, sd * 3.9, 3 + 9 * f[1], -10 + f[0], sd * 0.1, 0, -1, -38 * f[1]);
            } else if (kind == CRAWL) {
                double u = dist / 18.5, ph = 2 * Math.PI * u;
                double[] hand = step(u + shift, 0.65, 12), foot = step(u + shift + 0.5, 0.65, 12);
                set(p, 0, 8 + 0.35 * Math.sin(2 * ph), 0, -86 + 2 * Math.sin(2 * ph), 5 * Math.sin(ph),
                        6 * Math.sin(ph), -4 + 3 * Math.sin(2 * ph - 1), 5 * Math.sin(ph - 0.8),
                        -6 * Math.sin(ph), 8 - 7 * Math.max(0, Math.sin(2 * ph)));
                set(p, a, -sd * 0.8, -4.8 + 2.6 * hand[1], -25 + hand[0], -sd * 0.05, 0.75, 1,
                        84 - 30 * hand[1],
                        sd * 5, 3 + 2.6 * foot[1], 7 + foot[0], -sd * 0.08, 1, 0, -28 - 20 * foot[1]);
            } else {
                attack(p, side, frame);
            }
        }
        return p;
    }

    /** keys are {frame, sharpness, values...}; sharpness above 1 accelerates into the key like a strike */
    private static double[] key(double t, double[][] k) {
        int n = k[0].length - 2;
        double[] out = new double[n];
        double[] a = k[0], b = k[0];
        double u = 0;
        if (t >= k[k.length - 1][0]) a = b = k[k.length - 1];
        else for (int i = 1; i < k.length; i++) {
            if (t > k[i][0]) continue;
            if (t > k[i - 1][0]) {
                a = k[i - 1];
                b = k[i];
                u = (t - a[0]) / (b[0] - a[0]);
                u = b[1] > 0 ? Math.pow(u, b[1]) : u * u * (3 - 2 * u);
            }
            break;
        }
        for (int i = 0; i < n; i++) out[i] = a[i + 2] * (1 - u) + b[i + 2] * u;
        return out;
    }

    private static final double[][][] HAND = {
            {{0, 0, -4, -13, -11}, {8, 0, -4, -13, -11}, {21, 0, -15, 9, 9}, {27, 2.4, 3, -1, -23},
                    {32, 0, 15, -12, -9}, {42, 0, 6, -12, -8}, {54, 0, -6, 18, 3}, {57, 0, -6, 19, 5},
                    {62, 2.6, 1, -13, -20}, {67, 0, 1, -14, -19}, {75, 0, -4, -13, -11}},
            {{0, 0, 4, -13, -11}, {14, 0, 4, -13, -11}, {26, 0, 7, -9, -12}, {39, 0, 16, 9, 8},
                    {45, 2.4, -3, -1, -23}, {49, 0, -13, -11, -10}, {56, 0, 6, 18, 3}, {58, 0, 6, 19, 5},
                    {63, 2.6, -1, -13, -20}, {68, 0, -1, -14, -19}, {75, 0, 4, -13, -11}}};
    private static final double[][] TWIST = {{0, 0, 0}, {8, 0, 0}, {21, 0, -34}, {27, 2, 8}, {32, 0, 36},
            {39, 0, 32}, {45, 2, -10}, {50, 0, -30}, {56, 0, 0}, {75, 0, 0}};
    private static final double[][] LEAN = {{0, 0, -24}, {8, 0, -24}, {21, 0, -10}, {27, 2, -36},
            {34, 0, -24}, {39, 0, -14}, {45, 2, -36}, {50, 0, -30}, {57, 0, 4}, {62, 2.4, -55},
            {68, 0, -52}, {75, 0, -24}};
    private static final double[][] HIP = {{0, 0, 20, 0}, {21, 0, 20.5, 1}, {27, 2, 18.5, -4},
            {39, 0, 20, -3}, {45, 2, 18.5, -6}, {57, 0, 23, -5}, {62, 2.4, 15, -9}, {68, 0, 16, -8},
            {75, 0, 20, 0}};
    private static final double[][] MOUTH = {{0, 0, 4}, {8, 0, 4}, {21, 0, -22}, {27, 0, -30}, {34, 0, -12},
            {45, 0, -30}, {50, 0, -16}, {57, 0, -36}, {62, 0, -40}, {68, 0, -14}, {75, 0, 0}};

    private static void attack(float[] p, int side, double t) {
        double sd = side == 0 ? -1 : 1;
        double yaw = key(t, TWIST)[0];
        double[] hip = key(t, HIP);
        set(p, 0, hip[0], hip[1] * 0.6, key(t, LEAN)[0], yaw, 0, -6, yaw * 0.25,
                7 * Math.sin(t * 0.17), key(t, MOUTH)[0]);
        double[] off = key(t, HAND[side]);
        double pitch = Math.toDegrees(Math.atan2(-off[2], -off[1]));
        int a = 9 + side * 14;
        set(p, a, off[0], off[1], off[2], sd, 0.1, 0.55, Math.max(-20, Math.min(150, pitch)) + 8,
                sd * 5.2, 3, sd < 0 ? -6 : 5, sd * 0.45, 0, -1, 0);
    }

    // ---------------------------------------------------------------- matrices

    private static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    private static double[] add(double[] a, double[] b) {
        return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]);
    }

    private static double[] sub(double[] a, double[] b) {
        return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
    }

    private static double[] mul(double[] a, double s) {
        return v(a[0] * s, a[1] * s, a[2] * s);
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] unit(double[] a) {
        return mul(a, 1 / Math.max(1e-6, Math.sqrt(dot(a, a))));
    }

    private static double[] cross(double[] a, double[] b) {
        return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    private static double[][] rot(int axis, double degrees) {
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
        if (axis == 0) return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}};
        if (axis == 1) return new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
        return new double[][]{{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
    }

    private static double[][] mm(double[][] a, double[][] b) {
        double[][] r = new double[3][3];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++)
                for (int k = 0; k < 3; k++) r[i][j] += a[i][k] * b[k][j];
        return r;
    }

    private static double[] mv(double[][] m, double[] a) {
        return v(dot(m[0], a), dot(m[1], a), dot(m[2], a));
    }

    /** matrix that turns the model by m and puts the rest-pose point 'from' at 'to' */
    private static float[] place(double[][] m, double[] from, double[] to) {
        double[] t = sub(to, mv(m, from));
        float[] r = new float[12];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) r[i * 4 + j] = (float) m[i][j];
            r[i * 4 + 3] = (float) t[i];
        }
        return r;
    }

    private static double[] apply(float[] m, double[] a) {
        return v(m[0] * a[0] + m[1] * a[1] + m[2] * a[2] + m[3],
                m[4] * a[0] + m[5] * a[1] + m[6] * a[2] + m[7],
                m[8] * a[0] + m[9] * a[1] + m[10] * a[2] + m[11]);
    }

    private static double[][] basis(double[] dir, double[] pole) {
        double[] a = unit(dir), b = unit(sub(pole, mul(a, dot(pole, a)))), c = cross(a, b);
        return new double[][]{{a[0], b[0], c[0]}, {a[1], b[1], c[1]}, {a[2], b[2], c[2]}};
    }

    /** two-bone inverse kinematics: A-B-C are the rest joints */
    private static void limb(float[][] out, int at, double[] A, double[] B, double[] C, double[] root,
                             double[] target, double[] pole) {
        double a1 = Math.sqrt(dot(sub(B, A), sub(B, A))), a2 = Math.sqrt(dot(sub(C, B), sub(C, B)));
        double[] d = sub(target, root);
        double len = Math.min(Math.max(Math.sqrt(dot(d, d)), Math.abs(a1 - a2) + 0.5), a1 + a2 - 0.02);
        double[] u = unit(d);
        double[] reach = add(root, mul(u, len));
        double x = (a1 * a1 - a2 * a2 + len * len) / (2 * len);
        pole = unit(sub(pole, mul(u, dot(pole, u))));
        double[] joint = add(add(root, mul(u, x)), mul(pole, Math.sqrt(Math.max(a1 * a1 - x * x, 0))));
        double[] line = unit(sub(C, A));
        double[] restPole = sub(sub(B, A), mul(line, dot(sub(B, A), line)));
        double[][] rest1 = transpose(basis(sub(B, A), restPole)), rest2 = transpose(basis(sub(C, B), restPole));
        out[at] = place(mm(basis(sub(joint, root), pole), rest1), A, root);
        double[][] lower = mm(basis(sub(reach, joint), pole), rest2);
        out[at + 1] = place(lower, B, joint);
    }

    private static double[][] transpose(double[][] m) {
        return new double[][]{{m[0][0], m[1][0], m[2][0]}, {m[0][1], m[1][1], m[2][1]}, {m[0][2], m[1][2], m[2][2]}};
    }

    private static float[][] solve(float[] p, float wall) {
        float[][] out = new float[PARTS.length][];
        double[] hip = v(0, p[0], p[1]);
        double[][] torso = mm(rot(1, p[3]), mm(rot(2, p[4]), rot(0, p[2])));
        out[0] = place(torso, v(0, 23, 1), hip);
        double[] neck = apply(out[0], v(0, 42, -2));
        double[][] head = mm(rot(1, p[6]), mm(rot(2, p[7]), rot(0, p[5])));
        out[1] = place(head, v(0, 42, -2), neck);
        out[2] = out[1];
        out[3] = place(mm(head, rot(0, p[8])), v(0, 43, -3), apply(out[1], v(0, 43, -3)));
        for (int side = 0; side < 2; side++) {
            double sd = side == 0 ? -1 : 1;
            int a = 9 + side * 14, part = 4 + side * 4;
            double[] sh = apply(out[0], v(sd * 5.8, 38.3, -0.2));
            limb(out, part, v(sd * 5.8, 38.3, -0.2), v(sd * 8.6, 26.5, 2.2), v(sd * 8.8, 13.8, -2.6), sh,
                    add(sh, v(p[a], p[a + 1], p[a + 2])), v(p[a + 3], p[a + 4], p[a + 5]));
            double[] hp = apply(out[0], v(sd * 2.6, 23, 1));
            limb(out, part + 2, v(sd * 2.6, 23, 1), v(sd * 3.6, 13, -2.8), v(sd * 3.7, 3, 1.6), hp,
                    v(p[a + 7], p[a + 8], hp[2] + p[a + 9]), v(p[a + 10], p[a + 11], p[a + 12]));
        }
        if (wall > 0.001F) {                 // turn the whole crawl pose upright against a wall
            double[][] up = rot(0, 90 * wall);
            double[] move = v(0, 14 * wall, -5.6 * wall);
            for (int i = 0; i < out.length; i++) {
                float[] m = out[i];
                double[][] r = new double[3][3];
                for (int row = 0; row < 3; row++)
                    for (int col = 0; col < 3; col++) r[row][col] = m[row * 4 + col];
                out[i] = place(mm(up, r), v(0, 0, 0), add(mv(up, v(m[3], m[7], m[11])), move));
            }
        }
        return out;
    }
}
