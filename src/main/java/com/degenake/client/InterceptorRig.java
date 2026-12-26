package com.degenake.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Procedural body of the interceptor: four long limbs that feel for anything solid (floor, wall or
 * ceiling) and carry a headless knot between them. No Minecraft dependencies. Units are pixels.
 */
public final class InterceptorRig {
    public interface Rock {
        boolean solid(int x, int y, int z);
    }

    private static final double SCALE = 0.75;
    /** rest joints of each limb around the knot: root, three bends, wrist */
    private static final double[][][] REST = new double[4][5][];
    private static final double[][] CLAW = new double[4][];

    static {
        double[][][] model = {
                {{-3, 36, -7}, {-13, 47, -8}, {-25, 58, -12}, {-31, 33, -19}, {-27, 3, -24}},
                {{3, 36, -7}, {14, 44, -13}, {22, 49, -21}, {29, 27, -18}, {23, 3, -26}},
                {{-2.5, 31, 6}, {-12, 45, 13}, {-20, 54, 16}, {-22, 27, 27}, {-17, 2.5, 19}},
                {{2.5, 31, 6}, {13, 39, 16}, {24, 45, 21}, {30, 22, 15}, {27, 2.5, 8}}};
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 5; j++) {
                REST[i][j] = v(model[i][j][0] * SCALE, (model[i][j][1] - 34) * SCALE, (model[i][j][2] + 1) * SCALE);
            }
            CLAW[i] = REST[i][4];
        }
    }

    private static final double HEIGHT = 25.5;               // knot above the surface it walks on

    private static final class Foot {
        double[] from, to, at;
        double[] fromN, toN, n;
        double swing = 1, duration = 6, held;
        boolean holding;
    }

    private final Foot[] feet = new Foot[4];
    private final Random random = new Random();
    private Rock rock;
    private double[] up = {0, 1, 0}, fwd = {0, 0, -1}, offset = {0, 0, 0}, last;
    private double gait;

    /** name of a model part -> 3x4 matrix (row major), translation relative to the entity position */
    public final Map<String, float[]> pose = new LinkedHashMap<>();
    public final List<double[]> landings = new ArrayList<>();

    private double hatch = -1;
    private double[] strikeAt, hole;
    private int striker;
    private boolean striking;

    /**
     * @param time   seconds since it started climbing out of Steve, negative afterwards
     * @param strike point being hit right now, may be null
     */
    public void tick(Rock world, double[] pos, double[] lookAt, double time, double[] strike) {
        hatch = time;
        if (strike != null && !striking) striker ^= 1;
        striking = strike != null;
        strikeAt = strike;
        rock = world;
        landings.clear();
        double[] center = {pos[0], pos[1] + 7, pos[2]};
        double[] move = last == null ? new double[3] : sub(pos, last);
        boolean fresh = last == null || len(move) > 48;
        if (fresh) move = new double[3];
        double speed = len(move);
        last = pos.clone();

        // "down" is towards the nearby surfaces
        double[] wanted = new double[3];
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    double[] d = unit(v(x, y, z));
                    double hit = ray(center, d, 48);
                    if (hit < 48) wanted = add(wanted, mul(d, -(1 - hit / 48) * (1 - hit / 48) * (y < 0 ? 1.7 : 1)));
                }
        if (len(wanted) < 0.05) wanted = v(0, 1, 0);
        up = unit(add(up, mul(sub(unit(wanted), up), fresh ? 1 : 0.16)));
        double[] heading = speed > 0.4 ? move : lookAt != null ? sub(lookAt, center) : fwd;
        heading = sub(heading, mul(up, dot(heading, up)));
        if (len(heading) > 0.2) fwd = unit(add(fwd, mul(sub(unit(heading), fwd), fresh ? 1 : 0.22)));
        fwd = sub(fwd, mul(up, dot(fwd, up)));
        fwd = len(fwd) < 0.1 ? unit(cross(up, v(1, 0, 0))) : unit(fwd);

        double below = ray(center, mul(up, -1), 56), above = ray(center, up, 56);
        double height = below + above < HEIGHT * 2 ? (below + above) / 2 : HEIGHT;
        double[] aim = mul(up, below < 56 ? clamp(height - below, -18, 18) : 0);
        offset = fresh ? aim : add(offset, mul(sub(aim, offset), 0.25));
        gait += speed * 0.11;
        double[] c = add(add(center, offset), mul(up, speed > 0.8 ? 2.5 * Math.sin(gait * 2) : 0));

        double[][] fm = columns(unit(cross(up, mul(fwd, -1))), up, mul(fwd, -1));
        double pitch = speed > 0.8 ? 9 * Math.sin(gait * 2 - 1.3) : 0;
        double[][] body = mm(fm, rotX(pitch));
        double grow = 1;
        double[] knot = c;
        hole = null;
        if (hatch >= 0) {
            hole = add(add(pos, v(0, 19, 0)), mul(fwd, -2.5));
            double rise = ease(2.8, 5.1, hatch);
            knot = add(mul(hole, 1 - rise), mul(c, rise));
            grow = 0.2 + 0.8 * ease(0.8, 3.4, hatch);
        }
        if (hatch < 0 || hatch > 0.8) put("core", scale(body, grow), knot, pos);
        else pose.remove("core");
        for (int i = 0; i < 4; i++) limb(i, c, knot, body, fm, move, speed, pos, fresh);
    }

    private double reach(int i) {
        double r = 0;
        for (int j = 0; j < 4; j++) r += len(sub(REST[i][j + 1], REST[i][j]));
        return r * 0.96;
    }

    private void limb(int i, double[] c, double[] knot, double[][] body, double[][] fm, double[] move, double speed,
                      double[] pos, boolean fresh) {
        double[] root = add(c, mv(body, REST[i][0]));
        double[] ideal = add(c, mv(fm, CLAW[i]));
        Foot f = feet[i];
        if (f == null || fresh) {
            f = feet[i] = new Foot();
            grip(i, f, ideal, root, c);
            f.at = f.from = f.to;
            f.n = f.fromN = f.toN;
        }
        if (f.swing >= 1) {
            f.held++;
            double drift = len(sub(f.to, ideal)), stretch = len(sub(f.to, root));
            boolean must = stretch > reach(i) || drift > 58 || !f.holding && f.held > 4
                    || f.holding && !rock(sub(f.to, mul(f.toN, 4)));
            boolean wants = drift > 18;
            boolean busy = false;
            for (int j = 0; j < 4; j++) {
                if (j != i && feet[j] != null && feet[j].swing < 1 && i + j != 3) busy = true;   // diagonal pairs
            }
            if (must || wants && !busy && f.held > 1) {
                f.from = f.at;
                f.fromN = f.n;
                grip(i, f, add(ideal, mul(move, 4)), root, c);
                f.swing = 0;
                f.held = 0;
                f.duration = clamp(8 - speed * 0.7, 3, 8);
            }
        }
        if (f.swing < 1) {
            f.swing = Math.min(1, f.swing + 1 / f.duration);
            double e = f.swing * f.swing * (3 - 2 * f.swing), lift = Math.sin(Math.PI * f.swing);
            f.n = unit(add(add(mul(f.fromN, 1 - e), mul(f.toN, e)), v(1e-3, 0, 0)));
            f.at = add(add(mul(f.from, 1 - e), mul(f.to, e)), mul(f.n, 13 * lift));
            if (f.swing >= 1 && f.holding) landings.add(f.to.clone());
        }

        // the chain: start from the rest shape bent towards the claw, then pull both ends into place
        double[][] joints = new double[5][];
        double[] dRoot = sub(root, add(c, mv(fm, REST[i][0]))), dTip = sub(f.at, ideal);
        double[] share = {0, 0.2, 0.45, 0.75, 1};
        for (int j = 0; j < 5; j++) {
            joints[j] = add(add(c, mv(fm, REST[i][j])), add(mul(dRoot, 1 - share[j]), mul(dTip, share[j])));
        }
        double[] tip = f.at;
        if (strikeAt != null && i == striker) {              // one of the arms lashes out
            tip = strikeAt;
            f.held = 100;
            f.holding = false;
        }
        if (len(sub(tip, root)) > reach(i)) tip = add(root, mul(unit(sub(tip, root)), reach(i)));
        for (int pass = 0; pass < 8; pass++) {
            joints[4] = tip;
            for (int j = 3; j >= 0; j--) joints[j] = keep(joints[j + 1], joints[j], len(sub(REST[i][j + 1], REST[i][j])));
            joints[0] = root;
            for (int j = 1; j < 5; j++) joints[j] = keep(joints[j - 1], joints[j], len(sub(REST[i][j], REST[i][j - 1])));
            if (pass < 5) {                                  // push the bends out of rock
                for (int j = 1; j < 4; j++) {
                    if (rock(joints[j])) joints[j] = add(joints[j], mul(unit(sub(c, joints[j])), 7));
                }
            }
        }

        double out = 1, thick = 1;
        if (hole != null) {                                  // still coming out of Steve's back
            double start = new double[]{0.0, 0.45, 2.0, 2.3}[i];
            out = ease(start, start + 0.75, hatch);
            thick = 0.45 + 0.55 * ease(start + 0.3, start + 2.2, hatch);
            double land = ease(start + 0.75, start + 1.9, hatch);
            double side = i % 2 == 1 ? 1 : -1;
            double[] air = add(hole, mv(fm, mul(v(side * 9, i < 2 ? 17 : 8, i < 2 ? 6 : 11), SCALE)));
            double[] w = add(mul(hole, 1 - out), mul(air, out));
            if (hatch > start + 0.75) {
                w = add(add(mul(air, 1 - land), mul(joints[4], land)), mul(up, Math.sin(Math.PI * land) * 12));
            }
            double[] from = add(knot, mv(body, mul(REST[i][0], 0.25 + 0.75 * ease(2.8, 5.1, hatch))));
            for (int j = 0; j < 4; j++) {
                double fr = j * 0.27;
                double[] folded = add(add(mul(from, 1 - fr), mul(w, fr)),
                        mv(fm, mul(v(side * 3, 5, 2), Math.sin(Math.PI * fr) * out)));
                double g = j == 0 ? 0 : ease(start + 0.9 + 0.18 * (3 - j), start + 2.3 + 0.18 * (3 - j), hatch);
                joints[j] = j == 0 ? from : add(mul(folded, 1 - g), mul(joints[j], g));
                if (g < 1 && j > 0) {
                    joints[j] = add(joints[j], mul(v(random.nextGaussian(), random.nextGaussian(),
                            random.nextGaussian()), 0.5 * (1 - g) * out));
                }
            }
            joints[4] = w;
        }
        for (int j = 0; j < 4; j++) {
            String name = "limb" + i + "_" + j;
            if (out <= 0) {
                pose.remove(name);
                continue;
            }
            double[] axis = unit(sub(REST[i][j + 1], REST[i][j]));
            double stretch = len(sub(joints[j + 1], joints[j])) / len(sub(REST[i][j + 1], REST[i][j]));
            double[][] shape = new double[3][3];             // thinner while squeezing out, longer or shorter along the bone
            for (int a = 0; a < 3; a++)
                for (int b = 0; b < 3; b++)
                    shape[a][b] = (a == b ? thick : 0) + (stretch - thick) * axis[a] * axis[b];
            double[][] turn = mm(align(mv(fm, axis), unit(sub(joints[j + 1], joints[j]))), fm);
            double[][] m = mm(turn, shape);
            put(name, m, sub(joints[j], mv(m, REST[i][j])), pos);
        }
        if (out <= 0) {
            pose.remove("hand" + i);
            return;
        }
        double[][] hand = mm(align(up, f.n), fm);
        if (f.swing < 1) hand = mm(hand, rotX(-30 * Math.sin(Math.PI * f.swing)));
        hand = scale(hand, 0.35 + 0.65 * out);
        put("hand" + i, hand, sub(joints[4], mv(hand, REST[i][4])), pos);
    }

    private static double ease(double a, double b, double t) {
        double x = clamp((t - a) / (b - a), 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static double[][] scale(double[][] m, double s) {
        double[][] r = new double[3][3];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) r[i][j] = m[i][j] * s;
        return r;
    }

    private static double[] keep(double[] fixed, double[] moving, double length) {
        return add(fixed, mul(unit(sub(moving, fixed)), length));
    }

    /** Feel around the wanted spot and take hold of the closest surface within reach. */
    private void grip(int i, Foot f, double[] ideal, double[] root, double[] c) {
        double bestScore = 1e18;
        double[] best = null, bestN = null;
        double reach = reach(i);
        for (int k = 0; k < 90; k++) {
            double[] d;
            if (k == 0) d = sub(add(ideal, mul(up, -16)), c);
            else if (k < 50) {
                double spread = k < 20 ? 16 : 40;
                d = sub(add(ideal, v(random.nextGaussian() * spread, random.nextGaussian() * spread,
                        random.nextGaussian() * spread)), c);
            } else {
                d = v(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
            }
            d = unit(d);
            double[] prev = c;
            for (double t = 3; t < reach + 24; t += 3) {
                double[] p = add(c, mul(d, t));
                if (rock(p)) {
                    double[] n = face(prev, p);
                    double[] spot = add(prev, mul(n, 0));
                    // settle onto the face itself
                    for (int a = 0; a < 3; a++) {
                        if (n[a] != 0) spot[a] = Math.floor(p[a] / 16) * 16 + (n[a] > 0 ? 16 : 0) + n[a] * 1.8;
                    }
                    double dist = len(sub(spot, root));
                    double score = len(sub(spot, ideal)) + Math.max(0, dist - reach * 0.92) * 8
                            + Math.max(0, 22 - dist) * 2;
                    for (int j = 0; j < 4; j++) {
                        if (j != i && feet[j] != null && feet[j].to != null && len(sub(feet[j].to, spot)) < 14) score += 30;
                    }
                    if (score < bestScore && !rock(spot)) {
                        bestScore = score;
                        best = spot;
                        bestN = n;
                    }
                    break;
                }
                prev = p;
            }
        }
        f.holding = best != null && len(sub(best, root)) <= reach;
        if (f.holding) {
            f.to = best;
            f.toN = bestN;
        } else {                                             // nothing to hold: the arm hangs in the air
            double[] d = sub(ideal, root);
            f.to = add(root, mul(unit(d), Math.min(len(d), reach * 0.8)));
            f.toN = up.clone();
        }
    }

    /** the side of the block that was entered going from a to b */
    private double[] face(double[] a, double[] b) {
        double[] n = new double[3];
        double best = -1;
        for (int k = 0; k < 3; k++) {
            if (Math.floor(a[k] / 16) == Math.floor(b[k] / 16)) continue;
            double[] probe = b.clone();
            probe[k] = a[k];
            double s = (rock(probe) ? 0 : 10) + Math.abs(b[k] - a[k]);
            if (s > best) {
                best = s;
                n = new double[3];
                n[k] = a[k] > b[k] ? 1 : -1;
            }
        }
        return best < 0 ? up.clone() : n;
    }

    private boolean rock(double[] p) {
        return rock.solid((int) Math.floor(p[0] / 16), (int) Math.floor(p[1] / 16), (int) Math.floor(p[2] / 16));
    }

    private double ray(double[] from, double[] dir, double max) {
        for (double t = 4; t < max; t += 4)
            if (rock(add(from, mul(dir, t)))) return t;
        return max;
    }

    private void put(String name, double[][] m, double[] t, double[] origin) {
        float[] r = new float[12];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) r[i * 4 + j] = (float) m[i][j];
            r[i * 4 + 3] = (float) (t[i] - origin[i]);
        }
        pose.put(name, r);
    }

    /** rotation that turns unit vector a onto unit vector b */
    private static double[][] align(double[] a, double[] b) {
        double[] x = cross(a, b);
        double c = dot(a, b);
        if (c < -0.999) {
            double[] s = unit(cross(a, Math.abs(a[0]) < 0.9 ? v(1, 0, 0) : v(0, 1, 0)));
            double[][] r = new double[3][3];
            for (int i = 0; i < 3; i++)
                for (int j = 0; j < 3; j++) r[i][j] = 2 * s[i] * s[j] - (i == j ? 1 : 0);
            return r;
        }
        double[][] k = {{0, -x[2], x[1]}, {x[2], 0, -x[0]}, {-x[1], x[0], 0}};
        double[][] kk = mm(k, k), r = new double[3][3];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) r[i][j] = (i == j ? 1 : 0) + k[i][j] + kk[i][j] / (1 + c);
        return r;
    }

    private static double[][] rotX(double degrees) {
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
        return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}};
    }

    private static double clamp(double x, double a, double b) {
        return Math.max(a, Math.min(b, x));
    }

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

    private static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    private static double[] unit(double[] a) {
        return mul(a, 1 / Math.max(1e-9, len(a)));
    }

    private static double[] cross(double[] a, double[] b) {
        return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    private static double[][] columns(double[] a, double[] b, double[] c) {
        return new double[][]{{a[0], b[0], c[0]}, {a[1], b[1], c[1]}, {a[2], b[2], c[2]}};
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
