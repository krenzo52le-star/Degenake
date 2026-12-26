package com.degenake.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Procedural body of the cave dweller: it feels for block lips, wraps each finger until it touches rock
 * and swings its elbows out of the way. No Minecraft dependencies. Units are pixels (16 per block), world space.
 */
public final class ShadeRig {
    public interface Rock {
        boolean solid(int x, int y, int z);
    }

    // ---------------------------------------------------------------- shape, read from shade.rig
    private static final class Digit {
        String name;
        double[][] joints;
        double[][][] segs;
    }

    private static final class Shape {
        double[] a, b, c;
        double[][] up, low;
        final List<Digit> digits = new ArrayList<>();
    }

    /** order: right arm, left arm, right leg, left leg */
    private final Shape[] shapes = new Shape[4];

    private static final double[][] HOME = {{-32, -36, -30}, {32, -36, -30}, {-28, -36, 24}, {28, -36, 24}};
    private static final double[] CEN = {0, 44, -3};
    private static final double[] UP = {0, 1, 0};

    private static final class Limb {
        double[] w0, w1;          // wrist: start and end of the current step
        double[][] h0, h1;        // hand frames
        double[][] a0, a1;        // finger angles
        double swing = 1;         // 1 = planted
        double duration = 8, rest, held;
        double pole;
    }

    private final Limb[] limbs = new Limb[4];
    private final Random random = new Random();
    private Rock rock;
    private double[] up = {0, 1, 0}, fwd = {0, 0, -1}, body, last;
    private double gait, twitch, age;

    /** name of a model part -> 3x4 matrix (row major), translation relative to the entity position */
    public final Map<String, float[]> pose = new LinkedHashMap<>();
    /** where claws touched rock this tick (world pixels) */
    public final List<double[]> landings = new ArrayList<>();
    public boolean cracked;

    public ShadeRig(InputStream in) throws IOException {
        for (int i = 0; i < 4; i++) shapes[i] = new Shape();
        Map<String, Digit> digits = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] t = line.split(" ");
                if (t[0].equals("seg")) {
                    digits.get(t[1]).segs[Integer.parseInt(t[2])] = points(t, 3);
                    continue;
                }
                Shape s = shapes[(t[1].equals("leg") ? 2 : 0) + Integer.parseInt(t[2])];
                if (t[0].equals("limb")) {
                    double[][] p = points(t, 3);
                    s.a = p[0];
                    s.b = p[1];
                    s.c = p[2];
                } else if (t[0].equals("up")) s.up = points(t, 3);
                else if (t[0].equals("low")) s.low = points(t, 3);
                else {
                    Digit d = new Digit();
                    d.name = t[3];
                    d.joints = points(t, 4);
                    d.segs = new double[d.joints.length][][];
                    s.digits.add(d);
                    digits.put(d.name, d);
                }
            }
        }
    }

    private static double[][] points(String[] t, int from) {
        double[][] p = new double[(t.length - from) / 3][3];
        for (int i = 0; i < p.length; i++)
            for (int j = 0; j < 3; j++) p[i][j] = Double.parseDouble(t[from + i * 3 + j]);
        return p;
    }

    // ---------------------------------------------------------------- one tick

    /**
     * @param pos      entity position in pixels (bottom centre of its hitbox)
     * @param lookAt   what the head turns to, may be null
     * @param grab     what the right hand is reaching for, may be null
     * @param airborne true while it leaps
     * @param still    true while it pretends to be a statue
     */
    public void tick(Rock world, double[] pos, double[] lookAt, double[] grab, boolean airborne, boolean still) {
        rock = world;
        age++;
        landings.clear();
        cracked = false;
        double[] center = {pos[0], pos[1] + 7, pos[2]};
        double[] move = last == null ? new double[3] : sub(pos, last);
        double speed = len(move);
        if (speed > 48) {                      // teleported
            move = new double[3];
            speed = 0;
            body = null;
        }
        last = pos.clone();

        // which way is "down": away from the rock around it
        double[] wanted = new double[3];
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    double[] d = unit(v(x, y, z));
                    double hit = ray(center, d, 44);
                    if (hit < 44) {
                        double w = (1 - hit / 44) * (1 - hit / 44) * (y < 0 ? 1.7 : 1);
                        wanted = add(wanted, mul(d, -w));
                    }
                }
        if (len(wanted) < 0.05) wanted = UP;
        boolean fresh = body == null;
        up = unit(add(up, mul(sub(unit(wanted), up), fresh ? 1 : 0.18)));

        double[] heading = speed > 0.4 ? move : lookAt != null ? sub(lookAt, center) : fwd;
        heading = sub(heading, mul(up, dot(heading, up)));
        if (len(heading) > 0.2) fwd = unit(add(fwd, mul(sub(unit(heading), fwd), fresh ? 1 : still ? 0 : 0.2)));
        fwd = sub(fwd, mul(up, dot(fwd, up)));
        fwd = len(fwd) < 0.1 ? unit(cross(up, v(1, 0, 0))) : unit(fwd);

        // keep the torso off the surface, or centred when the passage is narrow
        double below = ray(center, mul(up, -1), 56), above = ray(center, up, 56);
        double height = 34;
        if (below + above < 68) height = (below + above) / 2;
        double shift = below < 56 ? Math.max(-24, Math.min(24, height - below)) : 0;
        double[] offset = mul(up, shift);
        double[] oldOffset = body == null ? offset : body;
        body = add(oldOffset, mul(sub(offset, oldOffset), 0.25));
        double[] c = add(center, body);

        double[][] fm = columns(unit(cross(up, mul(fwd, -1))), up, mul(fwd, -1));
        boolean running = speed > 2.6;
        gait += speed * (running ? 0.16 : 0.1);
        double sway = (running ? 4 : 6) * Math.sin(gait);
        double pitch = -34 + (running ? -14 + 11 * Math.cos(gait) : 0);
        double[][] torso = mm(mm(fm, rot(2, sway)), rot(0, pitch));
        double[] torsoAt = sub(c, mv(torso, CEN));
        put("torso", torso, torsoAt, pos);
        head(torso, torsoAt, lookAt, pos, still);

        for (int i = 0; i < 4; i++) {
            double[] root = add(mv(torso, shapes[i].a), torsoAt);
            limb(i, c, fm, root, move, speed, pos, grab, airborne, still, fresh);
        }
    }

    private void head(double[][] torso, double[] torsoAt, double[] lookAt, double[] pos, boolean still) {
        double[] neck = add(mv(torso, v(0, 54, -13)), torsoAt);
        double[] to = lookAt == null ? fwd : unit(sub(lookAt, neck));
        double[] back = mul(to, -1);
        double[] right = cross(UP, back);
        right = len(right) < 0.05 ? v(1, 0, 0) : unit(right);
        double[][] m = columns(right, cross(back, right), back);
        if (!still && twitch <= 0 && random.nextInt(110) == 0) {
            twitch = 14;
            cracked = true;
        }
        if (twitch > 0) twitch--;
        double tw = Math.exp(-Math.pow((twitch - 7) / 4.0, 2)) * (twitch > 0 ? 1 : 0);
        double roll = still ? 14 : 12 * Math.sin(age * 0.045) + 55 * tw;
        m = mm(m, rot(2, roll));
        double[] at = sub(neck, mv(m, v(0, 53.5, -14)));
        put("head", m, at, pos);
        put("eyes", m, at, pos);
    }

    private double reach(int i) {
        Shape s = shapes[i];
        return (len(sub(s.b, s.a)) + len(sub(s.c, s.b))) * 0.98;
    }

    private void limb(int i, double[] c, double[][] fm, double[] root, double[] move, double speed, double[] pos,
                      double[] grab, boolean airborne, boolean still, boolean fresh) {
        Shape s = shapes[i];
        Limb l = limbs[i];
        double[] ideal = add(c, mv(fm, HOME[i]));
        if (l == null || fresh) {
            limbs[i] = l = new Limb();
            plant(i, l, ideal, root, fm);
            l.w0 = l.w1;
            l.h0 = l.h1;
            l.a0 = l.a1;
        }
        boolean arm = i < 2;
        boolean reaching = grab != null && i == 0;

        if (l.swing >= 1 && !airborne && !reaching) {
            l.held++;
            double drift = len(sub(l.w1, ideal)), stretch = len(sub(l.w1, root));
            boolean wants = drift > (speed > 2.6 ? 30 : 22) && !still;
            boolean must = stretch > reach(i) + 4 || drift > 70 || rock(l.w1);
            int other = 0;
            boolean clash = false;
            for (int j = 0; j < 4; j++) {
                if (j == i || limbs[j] == null || limbs[j].swing >= 1) continue;
                other++;
                if ((j + i) != 3) clash = true;      // only diagonal pairs move together
            }
            if (must || wants && !clash && other < 2 && l.held > 2) {
                l.w0 = l.w1;
                l.h0 = l.h1;
                l.a0 = l.a1;
                double[] lead = add(ideal, mul(move, 6));
                plant(i, l, lead, root, fm);
                l.swing = 0;
                l.held = 0;
                l.duration = Math.max(3, Math.min(10, 11 - speed * 2.2));
            }
        }

        double[] wrist = l.w1;
        double[][] hand = l.h1;
        double[][] angles = copy(l.a1);
        if (l.swing < 1) {
            l.swing = Math.min(1, l.swing + 1 / l.duration);
            double q = l.swing, e = ease(q), lift = Math.sin(Math.PI * q);
            double[] n = unit(add(mul(column(l.h0, 1), 1 - e), add(mul(column(l.h1, 1), e), v(1e-3, 0, 0))));
            double[] backward = unit(add(mul(column(l.h0, 2), 1 - e), add(mul(column(l.h1, 2), e), v(0, 0, 1e-3))));
            hand = mm(frame(n, mul(backward, -1)), rot(0, -25 * lift));
            wrist = add(mul(l.w0, 1 - e), mul(l.w1, e));
            wrist = add(wrist, add(mul(n, 9 * lift), mul(sub(root, wrist), 0.22 * lift)));
            for (int j = 0; j < angles.length; j++) {
                double open = ease(q / 0.3 - j * 0.08), fan = ease((q - 0.5 - j * 0.04) / 0.35);
                for (int k = 0; k < angles[j].length; k++) {
                    double fist = angles[j].length == 3 ? new double[]{-5, -60, -70}[k] : new double[]{-30, -50}[k];
                    angles[j][k] = (l.a0[j][k] * (1 - open) + fist * open) * (1 - fan) + fan(angles[j].length, k) * fan;
                }
            }
            if (l.swing >= 1) landings.add(l.w1.clone());
        } else if (!still) {                                 // impatient drumming, finger by finger
            for (int j = 0; j < angles.length; j++) {
                double tap = Math.exp(-Math.pow(((age + i * 17) % 90 - 40 - j * 3) / 2.0, 2));
                angles[j][0] += 16 * tap;
                angles[j][angles[j].length - 1] -= 12 * tap;
            }
        } else if (random.nextInt(9) == 0 && angles.length > 0) {
            angles[random.nextInt(angles.length)][0] += 9;
        }

        // airborne: limbs gather, then reach for the far side
        l.rest += ((airborne ? 1 : 0) - l.rest) * 0.35;
        if (l.rest > 0.02) {
            double f = l.rest;
            double[] tuck = add(c, mv(fm, v(HOME[i][0] * 0.7, HOME[i][1] * 0.6, HOME[i][2] * 1.1)));
            wrist = add(mul(wrist, 1 - f), mul(tuck, f));
            hand = frame(unit(add(mul(column(hand, 1), 1 - f), mul(column(fm, 1), f))), fwd);
            for (double[] row : angles)
                for (int k = 0; k < row.length; k++) row[k] = row[k] * (1 - f) + fan(row.length, k) * f;
            if (!airborne && f < 0.5 && l.swing >= 1 && len(sub(l.w1, root)) > reach(i)) l.held = 3;
        }
        if (reaching) {                                      // the long arm comes for the player
            double[] dir = unit(sub(grab, root));
            double dist = len(sub(grab, root));
            wrist = sub(grab, mul(dir, 12));
            double[] side = cross(dir, UP);
            double[] n = len(side) < 0.1 ? v(1, 0, 0) : unit(cross(side, dir));
            hand = frame(n, dir);
            boolean closed = dist < reach(i) + 6;
            for (double[] row : angles)
                for (int k = 0; k < row.length; k++) row[k] = closed ? (k == 0 ? -15 : -50) : fan(row.length, k);
            l.swing = 0;
            l.w0 = l.w1 = wrist;
            l.h0 = l.h1 = hand;
            l.a0 = l.a1 = copy(angles);
            l.duration = 6;
        }

        // elbow: turn it about the arm until neither bone is inside rock, but never jerk
        double best = 1e18, angle = l.pole;
        for (int d : new int[]{0, 8, -8, 16, -16, 30, -30, 50, -50, 80, -80, 130, -130, 180}) {
            double a = l.pole + d;
            double wrapped = ((a + 180) % 360 + 360) % 360 - 180;
            Solved t = solve(i, root, wrist, fm, a);
            double cost = hits(s.up, t.m1, t.o1) * 10 + hits(s.low, t.m2, t.o2) * 10
                    + Math.abs(d) * 0.08 + Math.abs(wrapped) * 0.015;
            if (cost < best) {
                best = cost;
                angle = a;
            }
            if (d == 0 && cost < 3) break;
        }
        l.pole += Math.max(-25, Math.min(25, angle - l.pole));
        Solved t = solve(i, root, wrist, fm, l.pole);

        String side = i % 2 == 0 ? "R" : "L";
        put((arm ? "arm" : "leg") + side, t.m1, t.o1, pos);
        put((arm ? "fore" : "shin") + side, t.m2, t.o2, pos);
        double[] handAt = sub(t.end, mv(hand, s.c));
        put((arm ? "hand" : "foot") + side, hand, handAt, pos);
        for (int j = 0; j < s.digits.size(); j++) {
            Digit d = s.digits.get(j);
            double[][] m = hand;
            double[] o = handAt;
            for (int k = 0; k < d.joints.length; k++) {
                double[][] r = rot(0, angles[j][k]);
                o = add(o, mv(m, sub(d.joints[k], mv(r, d.joints[k]))));
                m = mm(m, r);
                put(d.name + "_" + k, m, o, pos);
            }
        }
    }

    private static double fan(int bones, int k) {
        return bones == 3 ? new double[]{28, 14, 24}[k] : 20;
    }

    private static final class Solved {
        double[][] m1, m2;
        double[] o1, o2, end;
    }

    /** two-bone reach with the elbow swung by 'angle' degrees */
    private Solved solve(int i, double[] root, double[] wrist, double[][] fm, double angle) {
        Shape s = shapes[i];
        double l1 = len(sub(s.b, s.a)), l2 = len(sub(s.c, s.b));
        double[] d = sub(wrist, root);
        double dist = Math.min(Math.max(len(d), Math.abs(l1 - l2) + 1), l1 + l2 - 0.05);
        double[] u = unit(d);
        Solved r = new Solved();
        r.end = add(root, mul(u, dist));
        double x = (l1 * l1 - l2 * l2 + dist * dist) / (2 * dist);
        double[] pole = mv(fm, v(i % 2 == 0 ? -1 : 1, 0.9, i < 2 ? 0.1 : -0.15));
        pole = unit(sub(pole, mul(u, dot(pole, u))));
        double q = Math.toRadians(angle);
        pole = add(mul(pole, Math.cos(q)), mul(cross(u, pole), Math.sin(q)));
        double[] joint = add(root, add(mul(u, x), mul(pole, Math.sqrt(Math.max(l1 * l1 - x * x, 0)))));
        double[] axis = unit(sub(s.c, s.a)), ab = sub(s.b, s.a);
        double[] restPole = unit(sub(ab, mul(axis, dot(ab, axis))));
        r.m1 = mm(basis(sub(joint, root), pole), transpose(basis(sub(s.b, s.a), restPole)));
        r.m2 = mm(basis(sub(r.end, joint), pole), transpose(basis(sub(s.c, s.b), restPole)));
        r.o1 = sub(root, mv(r.m1, s.a));
        r.o2 = sub(joint, mv(r.m2, s.b));
        return r;
    }

    // ---------------------------------------------------------------- choosing a grip

    private static final class Grip implements Comparable<Grip> {
        double score;
        double[] wrist;
        double[][] hand;

        @Override
        public int compareTo(Grip o) {
            return Double.compare(score, o.score);
        }
    }

    private void plant(int i, Limb l, double[] ideal, double[] root, double[][] fm) {
        double reach = reach(i), above = i < 2 ? 4.5 : 4.2, behind = i < 2 ? 4 : 3;
        double[] side = mv(fm, v(i % 2 == 0 ? -1 : 1, 0, 0));
        List<Grip> found = new ArrayList<>();
        int[] cell = new int[3];
        for (int k = 0; k < 3; k++) cell[k] = (int) Math.floor(ideal[k] / 16);
        // lips: grid edges with exactly one solid block of the four around them
        for (int axis = 0; axis < 3; axis++) {
            int u = axis == 0 ? 1 : 0, w = axis == 2 ? 1 : 2;
            for (int a = -2; a <= 2; a++)
                for (int b = -2; b <= 3; b++)
                    for (int d = -2; d <= 3; d++) {
                        int[] g = cell.clone();
                        g[axis] += a;
                        g[u] += b;
                        g[w] += d;
                        int count = 0, su = 0, sw = 0;
                        for (int du = -1; du <= 0; du++)
                            for (int dw = -1; dw <= 0; dw++) {
                                int[] q = g.clone();
                                q[u] += du;
                                q[w] += dw;
                                if (rock.solid(q[0], q[1], q[2])) {
                                    count++;
                                    su = du;
                                    sw = dw;
                                }
                            }
                        if (count != 1) continue;
                        double[] nu = new double[3], nw = new double[3];
                        nu[u] = su == -1 ? 1 : -1;
                        nw[w] = sw == -1 ? 1 : -1;
                        for (int off = 5; off <= 11; off += 6) {
                            double[] e = new double[3];
                            e[axis] = g[axis] * 16 + off;
                            e[u] = g[u] * 16;
                            e[w] = g[w] * 16;
                            candidate(found, e, nu, nw, ideal, root, side, reach, above, behind, 0);
                            candidate(found, e, nw, nu, ideal, root, side, reach, above, behind, 0);
                        }
                    }
        }
        // flat rock, when no lip is close
        for (int a = -2; a <= 2; a++)
            for (int b = -2; b <= 2; b++)
                for (int d = -2; d <= 2; d++) {
                    int[] g = {cell[0] + a, cell[1] + b, cell[2] + d};
                    if (!rock.solid(g[0], g[1], g[2])) continue;
                    for (int axis = 0; axis < 3; axis++)
                        for (int sg = -1; sg <= 1; sg += 2) {
                            int[] q = g.clone();
                            q[axis] += sg;
                            if (rock.solid(q[0], q[1], q[2])) continue;
                            double[] n = new double[3];
                            n[axis] = sg;
                            double[] e = {g[0] * 16 + 8, g[1] * 16 + 8, g[2] * 16 + 8};
                            e = add(e, mul(n, 8));
                            double[] ahead = sub(fwd, mul(n, dot(fwd, n)));
                            if (len(ahead) < 0.2) ahead = sub(UP, mul(n, dot(UP, n)));
                            if (len(ahead) < 0.2) ahead = v(1, 0, 0);
                            candidate(found, e, n, unit(ahead), ideal, root, side, reach, above, behind, 14);
                        }
                }
        Collections.sort(found);
        Grip best = null;
        double bestCost = 1e18;
        for (int j = 0; j < Math.min(14, found.size()); j++) {
            Grip g = found.get(j);
            Solved t = solve(i, root, g.wrist, fm, l.pole);
            double cost = g.score + 4 * (hits(shapes[i].up, t.m1, t.o1) + hits(shapes[i].low, t.m2, t.o2));
            if (cost < bestCost) {
                bestCost = cost;
                best = g;
            }
            if (cost == g.score) break;
        }
        if (best == null) {                                   // nothing to hold: let the limb hang
            double[] d = sub(ideal, root);
            l.w1 = add(root, mul(unit(d), Math.min(len(d), reach * 0.8)));
            l.h1 = frame(up, fwd);
            l.a1 = new double[shapes[i].digits.size()][];
            for (int j = 0; j < l.a1.length; j++)
                l.a1[j] = i < 2 ? new double[]{-10, -30, -30} : new double[]{-15, -25};
            return;
        }
        l.w1 = best.wrist;
        l.h1 = best.hand;
        l.a1 = wrap(i, best.wrist, best.hand);
    }

    private void candidate(List<Grip> out, double[] e, double[] n, double[] over, double[] ideal, double[] root,
                           double[] side, double reach, double above, double behind, double penalty) {
        double[] w = add(e, sub(mul(n, above), mul(over, behind)));
        double dist = len(sub(w, root));
        if (dist > reach || dist < 10 || dot(sub(root, e), n) <= 1 || rock(w)) return;
        Grip g = new Grip();
        double[] rel = unit(sub(e, root));
        g.score = len(sub(e, ideal)) * 0.7 + Math.abs(dist - reach * 0.66) * 0.45
                + 25 * Math.max(-dot(rel, over), 0) + 1.5 * Math.max(-dot(sub(e, root), side), 0) + penalty;
        g.wrist = w;
        g.hand = frame(n, over);
        out.add(g);
    }

    /** bend every finger joint until it meets the block */
    private double[][] wrap(int i, double[] wrist, double[][] hand) {
        Shape s = shapes[i];
        double[][] result = new double[s.digits.size()][];
        for (int j = 0; j < result.length; j++) {
            Digit d = s.digits.get(j);
            double[][] m = hand;
            double[] o = sub(wrist, mv(hand, s.c));
            result[j] = new double[d.joints.length];
            for (int k = 0; k < d.joints.length; k++) {
                int good = 999;
                for (int a = 50; a >= -110; a -= 5) {
                    double[][] r = rot(0, a);
                    double[] o2 = add(o, mv(m, sub(d.joints[k], mv(r, d.joints[k]))));
                    if (hits(d.segs[k], mm(m, r), o2) > 0) {
                        if (good != 999) break;
                    } else good = a;
                }
                if (good == 999) good = 20;
                if (good <= -110) good = d.joints.length == 3 ? new int[]{-20, -40, -45}[k] : new int[]{-20, -35}[k];
                double[][] r = rot(0, good);
                o = add(o, mv(m, sub(d.joints[k], mv(r, d.joints[k]))));
                m = mm(m, r);
                result[j][k] = good;
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- rock queries

    private boolean rock(double[] p) {
        return rock.solid((int) Math.floor(p[0] / 16), (int) Math.floor(p[1] / 16), (int) Math.floor(p[2] / 16));
    }

    private double ray(double[] from, double[] dir, double max) {
        for (double t = 4; t < max; t += 4)
            if (rock(add(from, mul(dir, t)))) return t;
        return max;
    }

    private int hits(double[][] pts, double[][] m, double[] o) {
        int n = 0;
        for (double[] p : pts)
            if (rock(add(mv(m, p), o))) n++;
        return n;
    }

    // ---------------------------------------------------------------- math

    private void put(String name, double[][] m, double[] t, double[] origin) {
        float[] r = new float[12];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) r[i * 4 + j] = (float) m[i][j];
            r[i * 4 + 3] = (float) (t[i] - origin[i]);
        }
        pose.put(name, r);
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

    private static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static double[][] columns(double[] a, double[] b, double[] c) {
        return new double[][]{{a[0], b[0], c[0]}, {a[1], b[1], c[1]}, {a[2], b[2], c[2]}};
    }

    private static double[] column(double[][] m, int i) {
        return v(m[0][i], m[1][i], m[2][i]);
    }

    /** hand frame: palm normal n, fingers pointing along 'ahead' */
    private static double[][] frame(double[] n, double[] ahead) {
        double[] back = sub(mul(ahead, -1), mul(n, -dot(ahead, n)));
        if (len(back) < 0.05) back = cross(n, Math.abs(n[0]) < 0.9 ? v(1, 0, 0) : v(0, 0, 1));
        back = unit(back);
        return columns(cross(n, back), n, back);
    }

    private static double[][] basis(double[] dir, double[] pole) {
        double[] a = unit(dir), b = unit(sub(pole, mul(a, dot(pole, a))));
        return columns(a, b, cross(a, b));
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

    private static double[][] transpose(double[][] a) {
        return new double[][]{{a[0][0], a[1][0], a[2][0]}, {a[0][1], a[1][1], a[2][1]}, {a[0][2], a[1][2], a[2][2]}};
    }

    private static double[] mv(double[][] m, double[] a) {
        return v(dot(m[0], a), dot(m[1], a), dot(m[2], a));
    }

    private static double[][] copy(double[][] a) {
        double[][] r = new double[a.length][];
        for (int i = 0; i < a.length; i++) r[i] = a[i].clone();
        return r;
    }
}
