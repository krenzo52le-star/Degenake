package com.degenake.client;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Procedural body of IKIRIS: standing as a dead tree, walking, running with one arm out, striking.
 * No Minecraft dependencies. Model units, feet at y = 0, facing -z. Poses are eased into each other,
 * which is what gives it its weight.
 */
public final class IkirisRig {
    public static final int TREE = 0, STAND = 1, WALK = 2, RUN = 3, KINDS = 4;
    private static final double[][] HIP = {{-3.2, 50, 0}, {3.2, 50, 0}};
    private static final double[][] KNEE = {{-5.6, 27, -3.6}, {4.6, 29, -2.6}};
    private static final double[][] FOOT = {{-6.2, 2.4, -2}, {7.6, 2.4, 4}};
    private static final double[][] SHOULDER = {{-6.4, 73.5, -2}, {6.4, 73.5, -2}};
    private static final double[][] ELBOW = {{-11.5, 54, 1}, {10.5, 58, -1}};
    private static final double[][] WRIST = {{-10.5, 31, -4.5}, {12.5, 37, -6}};
    private static final double[] WAIST = {0, 54, 0}, NECK = {0.3, 77, -4.5}, DOWN = {0, -1, 0};

    /** everything a pose decides, as one flat list so poses can be mixed */
    private static final int HIPS = 0, TX = 3, TY = 6, HX = 9, HY = 12, F = 15, TOE = 21, UP = 23, LOW = 29,
            PALM = 35, DRAG = 41, SIZE = 44;

    private final double[] weight = {1, 0, 0, 0};
    private final Random random = new Random();
    private double phase, time;

    /** name of a model part -> 3x4 matrix (row major) in model space */
    public final Map<String, float[]> pose = new LinkedHashMap<>();
    /** set on the tick a foot lands */
    public boolean stepped;

    /**
     * @param kind     which pose it is heading for
     * @param moved    distance covered this tick, model units
     * @param rate     how fast it changes into the new pose, 0..1
     * @param shiver   how hard it trembles
     * @param attack   ticks into an attack, or -1
     */
    public void tick(int kind, double moved, double rate, double shiver, int attack) {
        tick(kind, moved, rate, shiver, attack, -1);
    }

    /** With 'burrow' at 0 or more (ticks) it claws into the ground and screws itself down out of sight. */
    public void tick(int kind, double moved, double rate, double shiver, int attack, int burrow) {
        time += 0.05;
        for (int k = 0; k < KINDS; k++) weight[k] += ((k == kind ? 1 : 0) - weight[k]) * rate;
        double length = weight[RUN] > 0.5 ? 95 : 37.5, before = phase;
        phase += moved / length;
        stepped = moved > 0.3 && Math.floor(phase * 2) != Math.floor(before * 2);

        double[] p = new double[SIZE];
        for (int k = 0; k < KINDS; k++) {
            if (weight[k] < 1e-3) continue;
            double[] q = build(k);
            for (int i = 0; i < SIZE; i++) p[i] += q[i] * weight[k];
        }
        if (attack >= 0) strike(p, attack);
        if (burrow >= 0) dig(p, burrow);
        assemble(p, burrow >= 0 && burrow < 24 ? 0.3 + burrow * 0.04 : shiver);
        if (burrow >= 0) sink(burrow);
    }

    private static double ease(double a, double b, double t) {
        double x = Math.max(0, Math.min(1, (t - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    /** doubles over and drives its claws in; then the arms go up, the last thing you see */
    private void dig(double[] p, int t) {
        double down = ease(8, 24, t), raise = ease(42, 66, t);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            double[] up = column3(p, UP + 3 * i), low = column3(p, LOW + 3 * i), palm = column3(p, PALM + 3 * i);
            up = mix(up, unit(v(side * 0.35, -0.75, -0.75)), down);
            low = mix(low, unit(v(-side * 0.05, -1, -0.25)), down);
            palm = mix(palm, unit(v(0, -1, -0.2)), down);
            double twitch = Math.sin(t * 1.7 + i * 2) * 0.25 * ease(60, 75, t);
            up = mix(up, unit(v(side * 0.3, 1, -0.1 + twitch)), raise);
            low = mix(low, unit(v(side * 0.1 + twitch, 1, twitch)), raise);
            palm = mix(palm, unit(v(side * 0.2, 1, twitch)), raise);
            set(p, UP + 3 * i, up);
            set(p, LOW + 3 * i, low);
            set(p, PALM + 3 * i, palm);
        }
        double hunch = down * (1 - ease(40, 68, t));
        double[][] torso = mm(rot(0, 0.95 * hunch), basis(column3(p, TX), column3(p, TY)));
        set(p, TX, column(torso, 0));
        set(p, TY, column(torso, 1));
        p[HIPS + 1] -= 14 * hunch;
    }

    /** the whole body twists and goes under in jerks */
    private void sink(int t) {
        double x = Math.max(0, Math.min(1, (t - 26) / 60.0));
        double jerks = x + Math.sin(x * Math.PI * 12) / (Math.PI * 14);     // never goes back up
        double depth = 150 * Math.pow(Math.max(0, jerks), 1.25);
        double[][] spin = rot(1, 2.2 * ease(24, 86, t));
        for (float[] m : pose.values()) {
            double[][] r = new double[3][3];
            double[] at = v(m[3], m[7], m[11]);
            for (int i = 0; i < 3; i++)
                for (int j = 0; j < 3; j++) r[i][j] = m[i * 4 + j];
            r = mm(spin, r);
            at = mv(spin, at);
            at[1] -= depth;
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) m[i * 4 + j] = (float) r[i][j];
                m[i * 4 + 3] = (float) at[i];
            }
        }
    }

    private double[] build(int kind) {
        double[] p = new double[SIZE];
        double w = 2 * Math.PI * phase;
        boolean run = kind == RUN, walk = kind == WALK;
        double[][] torso = identity(), head = identity();
        double[] hips = v(0, 0, 0);
        if (kind == TREE) {
            torso = rot(2, 0.02);
            head = mm(rot(2, 0.28), rot(0, -0.05));
        } else if (kind == STAND) {
            torso = rot(0, 0.10);
            head = mm(rot(2, 0.14 + 0.05 * Math.sin(time * 0.7)), rot(0, -0.08));
        } else if (walk) {
            hips = v(1.7 * Math.sin(w + 0.5), -2.6 + 0.7 * Math.cos(2 * w - 1.3), 0);
            torso = mm(mm(rot(1, 0.09 * Math.sin(w)), rot(0, 0.10 + 0.035 * Math.sin(2 * w))),
                    rot(2, -0.045 * Math.sin(w + 0.5)));
            head = mm(rot(2, 0.14 * Math.sin(w * 0.5 + 0.8)), rot(0, -0.08 - 0.05 * Math.sin(2 * w - 1.4)));
        } else {
            hips = v(0.7 * Math.sin(w + 0.3), -6 + 0.6 * Math.cos(2 * w - 1.5), -1);
            torso = mm(mm(rot(1, 0.10 * Math.sin(w - 0.4)), rot(0, 0.40 + 0.025 * Math.sin(2 * w - 1.7))),
                    rot(2, -0.03 * Math.sin(w)));
            head = mm(mm(rot(1, 0.05 * Math.sin(w - 0.9)), rot(0, 0.06 + 0.03 * Math.sin(2 * w - 2.4))),
                    rot(2, 0.16 + 0.05 * Math.sin(w - 1.5)));
        }
        set(p, HIPS, hips);
        set(p, TX, column(torso, 0));
        set(p, TY, column(torso, 1));
        set(p, HX, column(head, 0));
        set(p, HY, column(head, 1));

        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            double[] foot = FOOT[i].clone();
            if (kind == TREE) foot = v(side * 2.2, 2.4, side * 0.6);
            if (walk || run) {
                double stride = run ? 38 : 24, duty = run ? 0.40 : 0.64;
                double u = (phase + 0.5 * i) % 1, dz, lift = 0, toe = 0;
                if (u < duty) dz = -stride / 2 + stride * u / duty;
                else {
                    double s = (u - duty) / (1 - duty), e = s * s * s * (s * (6 * s - 15) + 10);
                    dz = stride / 2 - stride * e;
                    double arc = Math.sin(Math.PI * s);
                    lift = run ? Math.pow(arc, 1.5) * 8 : arc * arc * 6;
                    toe = arc * (run ? 0.45 * (1 - s * 0.4) : 0.35 * (1 - s * 0.6));
                }
                foot = add(foot, v(run ? -side * 1.2 : 0, lift, dz));
                p[TOE + i] = toe;
            }
            set(p, F + 3 * i, foot);

            double[] upper = unit(sub(ELBOW[i], SHOULDER[i])), lower = unit(sub(WRIST[i], ELBOW[i])), palm = DOWN;
            double ph = w + (i == 0 ? Math.PI : 0);
            if (kind == TREE) {                              // arms raised like two broken limbs
                upper = unit(v(side * (i == 0 ? 0.75 : 0.45), i == 0 ? 0.45 : 0.9, 0.1));
                lower = unit(v(side * (i == 0 ? 0.15 : 0.55), 1, i == 0 ? -0.2 : 0.15));
                palm = unit(v(side * 0.25, 1, 0));
            } else if (walk) {
                upper = mv(rot(0, 0.17 * Math.sin(ph - 0.5)), upper);
                lower = mv(rot(0, 0.30 * Math.sin(ph - 1.3) - 0.04), lower);
                palm = mv(rot(0, 0.34 * Math.sin(ph - 2.0)), DOWN);
            } else if (run && i == 0) {                      // reaching for you
                upper = unit(v(-0.10 + 0.02 * Math.sin(w - 0.6), -0.14 + 0.035 * Math.sin(2 * w - 2.2), -1));
                lower = unit(v(0.05 + 0.03 * Math.sin(w - 1.2), 0.02 + 0.06 * Math.sin(2 * w - 3.0), -1));
                palm = unit(v(0, -0.12 + 0.08 * Math.sin(2 * w - 3.6), -1));
            } else if (run) {                                // the other one only drags along
                upper = unit(v(0.20, -1, 0.45 + 0.10 * Math.sin(w - 1.1)));
                lower = unit(v(0.06, -1, 0.75 + 0.14 * Math.sin(w - 1.7)));
                palm = mv(rot(0, -0.55 - 0.12 * Math.sin(w - 2.2)), DOWN);
            }
            set(p, UP + 3 * i, upper);
            set(p, LOW + 3 * i, lower);
            set(p, PALM + 3 * i, palm);
        }
        if (run) set(p, DRAG, v(0, 4, 8 + 2.5 * Math.sin(2 * w - 2) + Math.sin(time * 13)));
        if (walk) set(p, DRAG, v(1.6 * Math.sin(w - 1.6), 0, 2.6 * Math.sin(2 * w - 2.2)));
        return p;
    }

    /** right claw at tick 22, left at 37, both from above at 52 */
    private void strike(double[] p, int t) {
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            int hit = i == 1 ? 22 : 37;
            double raise = bump(t, hit - 6, 6), swing = bump(t, hit, 5);
            double high = bump(t, 46, 8), slam = bump(t, 53, 6);
            double[] up = column3(p, UP + 3 * i), low = column3(p, LOW + 3 * i), palm = column3(p, PALM + 3 * i);
            up = mix(up, unit(v(side * 0.9, 0.5, 0.2)), raise);
            low = mix(low, unit(v(side * 0.3, 1, -0.2)), raise);
            up = mix(up, unit(v(-side * 0.1, -0.35, -1)), swing);
            low = mix(low, unit(v(-side * 0.5, -0.45, -1)), swing);
            up = mix(up, unit(v(side * 0.4, 1, -0.2)), high);
            low = mix(low, unit(v(side * 0.1, 0.8, -0.6)), high);
            up = mix(up, unit(v(side * 0.1, -0.5, -1)), slam);
            low = mix(low, unit(v(-side * 0.1, -0.8, -0.7)), slam);
            palm = mix(palm, unit(low), Math.max(Math.max(raise, swing), Math.max(high, slam)));
            set(p, UP + 3 * i, up);
            set(p, LOW + 3 * i, low);
            set(p, PALM + 3 * i, palm);
        }
        double lean = 0.35 * bump(t, 53, 8) + 0.15 * bump(t, 22, 6) + 0.15 * bump(t, 37, 6);
        double[][] torso = mm(rot(0, lean), basis(column3(p, TX), column3(p, TY)));
        set(p, TX, column(torso, 0));
        set(p, TY, column(torso, 1));
        p[HIPS + 1] -= 5 * bump(t, 53, 8);
    }

    private void assemble(double[] p, double shiver) {
        double[] hips = column3(p, HIPS);
        double[][] torso = basis(column3(p, TX), column3(p, TY));
        double[][] head = mm(torso, basis(column3(p, HX), column3(p, HY)));
        double[] neck = add(add(mv(torso, sub(NECK, WAIST)), WAIST), hips);
        put("torso", torso, sub(add(WAIST, hips), mv(torso, WAIST)), shiver * 0.6);
        put("shreds", torso, add(sub(add(WAIST, hips), mv(torso, WAIST)), column3(p, DRAG)), shiver);
        put("head", head, sub(neck, mv(head, NECK)), shiver);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            // legs: two bones reaching from the hip to where the foot should be
            double[] hip = add(add(add(mv(torso, sub(add(HIP[i], v(0, -2, 0)), WAIST)), WAIST), hips), v(0, 2, 0));
            double l1 = len(sub(KNEE[i], HIP[i])), l2 = len(sub(FOOT[i], KNEE[i]));
            double[] d = sub(column3(p, F + 3 * i), hip);
            double dist = Math.min(len(d), l1 + l2 - 0.05);
            double[] u = unit(d), foot = add(hip, mul(u, dist));
            double x = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist);
            double[] pole = v(side * 0.15, 0, -1);
            pole = unit(sub(pole, mul(u, dot(pole, u))));
            double[] knee = add(hip, add(mul(u, x), mul(pole, Math.sqrt(Math.max(l1 * l1 - x * x, 0)))));
            bone("thigh" + i, HIP[i], KNEE[i], hip, knee, shiver * 0.4);
            bone("shin" + i, KNEE[i], FOOT[i], knee, foot, shiver * 0.3);
            double[][] flat = rot(0, -p[TOE + i]);
            put("foot" + i, flat, sub(foot, mv(flat, FOOT[i])), 0);

            double[] shoulder = add(add(mv(torso, sub(SHOULDER[i], WAIST)), WAIST), hips);
            double[] elbow = add(shoulder, mul(unit(column3(p, UP + 3 * i)), len(sub(ELBOW[i], SHOULDER[i]))));
            double[] wrist = add(elbow, mul(unit(column3(p, LOW + 3 * i)), len(sub(WRIST[i], ELBOW[i]))));
            bone("upper" + i, SHOULDER[i], ELBOW[i], shoulder, elbow, shiver * 0.6);
            bone("fore" + i, ELBOW[i], WRIST[i], elbow, wrist, shiver);
            double[][] hand = align(DOWN, unit(column3(p, PALM + 3 * i)));
            put("hand" + i, hand, sub(wrist, mv(hand, WRIST[i])), shiver);
        }
    }

    private void bone(String name, double[] a0, double[] b0, double[] a1, double[] b1, double shiver) {
        double[] axis = unit(sub(b0, a0));
        double stretch = len(sub(b1, a1)) / len(sub(b0, a0));
        double[][] shape = identity();
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) shape[i][j] += (stretch - 1) * axis[i] * axis[j];
        double[][] m = mm(align(axis, unit(sub(b1, a1))), shape);
        put(name, m, sub(a1, mv(m, a0)), shiver);
    }

    private void put(String name, double[][] m, double[] t, double shiver) {
        float[] r = new float[12];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) r[i * 4 + j] = (float) m[i][j];
            r[i * 4 + 3] = (float) (t[i] + random.nextGaussian() * shiver);
        }
        pose.put(name, r);
    }

    private static double bump(double t, double at, double width) {
        double x = (t - at) / width;
        return Math.exp(-x * x);
    }

    private static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    private static void set(double[] p, int at, double[] value) {
        System.arraycopy(value, 0, p, at, 3);
    }

    private static double[] column3(double[] p, int at) {
        return v(p[at], p[at + 1], p[at + 2]);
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

    private static double[] mix(double[] a, double[] b, double t) {
        return add(mul(a, 1 - t), mul(b, t));
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    private static double[] unit(double[] a) {
        return mul(a, 1 / Math.max(1e-9, len(a)));
    }

    private static double[] cross(double[] a, double[] b) {
        return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    private static double[][] identity() {
        return new double[][]{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
    }

    private static double[] column(double[][] m, int i) {
        return v(m[0][i], m[1][i], m[2][i]);
    }

    /** a proper rotation from a (possibly blended) x and y axis */
    private static double[][] basis(double[] x, double[] y) {
        double[] a = unit(x), b = unit(sub(y, mul(a, dot(y, a)))), c = cross(a, b);
        return new double[][]{{a[0], b[0], c[0]}, {a[1], b[1], c[1]}, {a[2], b[2], c[2]}};
    }

    private static double[][] rot(int axis, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        if (axis == 0) return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}};
        if (axis == 1) return new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
        return new double[][]{{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
    }

    private static double[][] align(double[] a, double[] b) {
        double c = dot(a, b);
        if (c < -0.99) {
            double[] s = unit(cross(a, Math.abs(a[0]) < 0.9 ? v(1, 0, 0) : v(0, 0, 1)));
            double[][] r = new double[3][3];
            for (int i = 0; i < 3; i++)
                for (int j = 0; j < 3; j++) r[i][j] = 2 * s[i] * s[j] - (i == j ? 1 : 0);
            return r;
        }
        double[] x = cross(a, b);
        double[][] k = {{0, -x[2], x[1]}, {x[2], 0, -x[0]}, {-x[1], x[0], 0}};
        double[][] kk = mm(k, k), r = identity();
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) r[i][j] += k[i][j] + kk[i][j] / (1 + c);
        return r;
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
}
