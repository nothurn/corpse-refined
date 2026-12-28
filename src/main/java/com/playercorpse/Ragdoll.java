package com.playercorpse;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A dead body made of heavy points on joints: chest, hips, head, hands and feet fall on their own and hold on to each other.
 * No lying position is given anywhere, the ground decides. The same start on the same blocks always ends the same way, so the
 * server and every player see one body. This file is identical in The Crooked Crawler and in Corpse: Refined.
 */
public final class Ragdoll {
    public static final float STEP = 1.0f / 60.0f;
    /** One pixel of a player model in blocks. */
    public static final float PX = 0.9375f / 16.0f;
    public static final int CHEST_L = 0, CHEST_R = 1, WAIST_L = 2, WAIST_R = 3, HEAD = 4, HAND_L = 5, HAND_R = 6;
    public static final int CUT_L = 0, CUT_R = 1, HIP_L = 2, HIP_R = 3, FOOT_L = 4, FOOT_R = 5;
    /** The whole body: the chest and the hips are the four corners of the trunk, the feet come after the hands. */
    public static final int WHOLE_FOOT_L = 7, WHOLE_FOOT_R = 8;

    public enum Part { WHOLE, UPPER, LOWER, PIECE }

    /** Gives every solid box that touches the asked space. */
    public interface Blocks {
        void near(AABB space, List<AABB> out);
    }

    // x to the left, y up from the soles, radius; all in pixels of the player model, z is 0
    private static final float[][] WHOLE = {{3.0f, 22, 2}, {-3.0f, 22, 2}, {2.4f, 13.4f, 2}, {-2.4f, 13.4f, 2}, {0, 27.6f, 3.7f}, {6, 13.6f, 1.8f}, {-6, 13.6f, 1.8f}, {2, 1.9f, 1.9f}, {-2, 1.9f, 1.9f}};
    private static final float[][] UPPER = {{3.0f, 22, 2}, {-3.0f, 22, 2}, {2.8f, 19.4f, 2}, {-2.8f, 19.4f, 2}, {0, 27.6f, 3.7f}, {6, 13.6f, 1.8f}, {-6, 13.6f, 1.8f}};
    private static final float[][] LOWER = {{2.8f, 16.6f, 2}, {-2.8f, 16.6f, 2}, {2.2f, 13.4f, 2}, {-2.2f, 13.4f, 2}, {2, 1.9f, 1.9f}, {-2, 1.9f, 1.9f}};
    private static final float[][] PIECE = {{0, 0, 1}};
    // first point, second point, shortest and longest distance as a share of the standing distance
    private static final float[][] TRUNK = {{0, 1, 1, 1}, {2, 3, 1, 1}, {0, 2, 1, 1}, {1, 3, 1, 1}, {0, 3, 1, 1}, {1, 2, 1, 1}};
    private static final float[][] HEAD_ARMS = {{4, 0, 0.96f, 1.04f}, {4, 1, 0.96f, 1.04f}, {4, 2, 0.80f, 1.01f}, {4, 3, 0.80f, 1.01f}, {5, 0, 1, 1}, {6, 1, 1, 1}, {5, 1, 0.80f, 1.36f}, {6, 0, 0.80f, 1.36f}, {5, 4, 0.52f, 9}, {6, 4, 0.52f, 9}, {5, 6, 0.42f, 9}};
    private static final float[][] LEGS = {{0, 2, 1, 1}, {1, 3, 1, 1}, {0, 3, 0.90f, 1.20f}, {1, 2, 0.90f, 1.20f}, {0, 1, 0.92f, 4.2f}};

    public final Part part;
    public final int count;
    /** Points in blocks, measured from the origin. */
    public final float[] at, before;
    public final double ox, oy, oz;
    private final float[] radius, weight;
    private final int[] a, b;
    private final float[] min, max;
    private final boolean[] touched;
    private final List<AABB> boxes = new ArrayList<>();
    public int steps;
    private int calm;
    public boolean resting;

    public Ragdoll(Part part, double ox, double oy, double oz) {
        this.part = part;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        float[][] p = shape(part);
        count = p.length;
        at = new float[count * 3];
        before = new float[count * 3];
        radius = new float[count];
        weight = new float[count];
        touched = new boolean[count];
        // The trunk is much heavier than hands, feet and head
        for (int k = 0; k < count; k++) weight[k] = k < 4 ? 0.35f : 1;
        List<float[]> rods = new ArrayList<>(part == Part.PIECE ? List.of() : List.of(TRUNK));
        if (part == Part.WHOLE || part == Part.UPPER) rods.addAll(List.of(HEAD_ARMS));
        if (part == Part.WHOLE || part == Part.LOWER) {
            int foot = part == Part.WHOLE ? 7 : 4;
            for (float[] r : LEGS) {
                int j = (int) r[1];
                rods.add(new float[] {r[0] + foot, j == 1 && r[0] == 0 ? foot + 1 : j, r[2], r[3]});
            }
            // The legs do not fold up into the body
            for (int side = 0; side < 2; side++) rods.add(new float[] {foot + side, side, part == Part.WHOLE ? 0.66f : 0.78f, 1.03f});
        }
        a = new int[rods.size()];
        b = new int[rods.size()];
        min = new float[rods.size()];
        max = new float[rods.size()];
        for (int k = 0; k < count; k++) radius[k] = p[k][2] * PX;
        for (int k = 0; k < rods.size(); k++) {
            float[] r = rods.get(k);
            a[k] = (int) r[0];
            b[k] = (int) r[1];
            float d = (float) Math.hypot(p[a[k]][0] - p[b[k]][0], p[a[k]][1] - p[b[k]][1]) * PX;
            min[k] = d * r[2];
            max[k] = d * r[3];
        }
    }

    /**
     * Any other body. Points: x, y, z, radius in blocks and how easily it is moved (1 = like a hand).
     * Rods: first point, second point, shortest and longest distance as a share of the distance in {@code points}.
     */
    public Ragdoll(float[][] points, List<float[]> rods, double ox, double oy, double oz) {
        this.part = null;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        count = points.length;
        at = new float[count * 3];
        before = new float[count * 3];
        radius = new float[count];
        weight = new float[count];
        touched = new boolean[count];
        for (int k = 0; k < count; k++) {
            radius[k] = points[k][3];
            weight[k] = points[k][4];
        }
        a = new int[rods.size()];
        b = new int[rods.size()];
        min = new float[rods.size()];
        max = new float[rods.size()];
        for (int k = 0; k < rods.size(); k++) {
            float[] r = rods.get(k);
            a[k] = (int) r[0];
            b[k] = (int) r[1];
            float[] p = points[a[k]], q = points[b[k]];
            float d = (float) Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
            min[k] = d * r[2];
            max[k] = d * r[3];
        }
    }

    private static float[][] shape(Part part) {
        return switch (part) {
            case WHOLE -> WHOLE;
            case UPPER -> UPPER;
            case LOWER -> LOWER;
            case PIECE -> PIECE;
        };
    }

    /** How the trunk is turned, from its four corners: x points to the right side of the body, y up, z to the back. */
    public static Quaternionf turn(Vector3f topL, Vector3f topR, Vector3f lowL, Vector3f lowR) {
        Vector3f x = new Vector3f(topR).sub(topL).add(lowR).sub(lowL);
        Vector3f y = new Vector3f(topL).add(topR).sub(lowL).sub(lowR);
        if (x.lengthSquared() < 1e-9f) x.set(1, 0, 0);
        x.normalize();
        y.fma(-y.dot(x), x);
        if (y.lengthSquared() < 1e-9f) y.set(0, 1, 0).fma(-x.y, x);
        y.normalize();
        Vector3f z = new Vector3f(x).cross(y);
        return new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
    }

    /** Where a point stands on an upright body, in blocks above the soles. */
    public Vector3f standing(int k) {
        float[] p = shape(part)[k];
        return new Vector3f(p[0] * PX, p[1] * PX, 0);
    }

    /** Puts a point somewhere and gives it a speed in blocks per second. */
    public void put(int k, float x, float y, float z, float vx, float vy, float vz) {
        at[k * 3] = x;
        at[k * 3 + 1] = y;
        at[k * 3 + 2] = z;
        before[k * 3] = x - vx * STEP;
        before[k * 3 + 1] = y - vy * STEP;
        before[k * 3 + 2] = z - vz * STEP;
    }

    public void step(Blocks world) {
        if (resting) return;
        steps++;
        for (int k = 0; k < count; k++) {
            for (int c = 0; c < 3; c++) {
                int i = k * 3 + c;
                float v = (at[i] - before[i]) * 0.996f;
                before[i] = at[i];
                at[i] += Math.max(-0.4f, Math.min(0.4f, v)) - (c == 1 ? 18.0f * STEP * STEP : 0);
            }
            touched[k] = false;
        }
        collect(world);
        for (int round = 0; round < 12; round++) {
            for (int k = 0; k < a.length; k++) rod(k);
            for (int k = 0; k < count; k++) push(k);
        }
        // What lies on the ground hardly slides; what is thrown against it loses its swing
        float fastest = 0;
        for (int k = 0; k < count; k++) {
            int i = k * 3;
            float keep = touched[k] ? 0.72f : 1.0f;
            for (int c = 0; c < 3; c++) {
                float v = (at[i + c] - before[i + c]) * keep;
                before[i + c] = at[i + c] - v;
                fastest = Math.max(fastest, Math.abs(v));
            }
        }
        calm = fastest < 0.0011f ? calm + 1 : 0;
        if (calm > 14 || steps > 720) {
            resting = true;
            System.arraycopy(at, 0, before, 0, at.length);
        }
    }

    private void rod(int k) {
        int i = a[k] * 3, j = b[k] * 3;
        float x = at[j] - at[i], y = at[j + 1] - at[i + 1], z = at[j + 2] - at[i + 2];
        float d = (float) Math.sqrt(x * x + y * y + z * z);
        float want = Math.max(min[k], Math.min(max[k], d));
        if (d == want) return;
        if (d < 1e-5f) {
            y = d = 1e-5f;
        }
        float wi = weight[a[k]], wj = weight[b[k]];
        float s = (d - want) / d / (wi + wj);
        at[i] += x * s * wi;
        at[i + 1] += y * s * wi;
        at[i + 2] += z * s * wi;
        at[j] -= x * s * wj;
        at[j + 1] -= y * s * wj;
        at[j + 2] -= z * s * wj;
    }

    private void collect(Blocks world) {
        double x0 = 1e9, y0 = 1e9, z0 = 1e9, x1 = -1e9, y1 = -1e9, z1 = -1e9;
        for (int k = 0; k < count; k++) {
            int i = k * 3;
            x0 = Math.min(x0, at[i]);
            x1 = Math.max(x1, at[i]);
            y0 = Math.min(y0, at[i + 1]);
            y1 = Math.max(y1, at[i + 1]);
            z0 = Math.min(z0, at[i + 2]);
            z1 = Math.max(z1, at[i + 2]);
        }
        boxes.clear();
        world.near(new AABB(ox + x0 - 0.4, oy + y0 - 0.6, oz + z0 - 0.4, ox + x1 + 0.4, oy + y1 + 0.4, oz + z1 + 0.4), boxes);
    }

    /** A point is a ball; it is pushed out of a block the shortest way, and out of the side it came from when it is deep inside. */
    private void push(int k) {
        int i = k * 3;
        float r = radius[k];
        for (AABB box : boxes) {
            double px = at[i] + ox, py = at[i + 1] + oy, pz = at[i + 2] + oz;
            double nx = Math.max(box.minX, Math.min(box.maxX, px)), ny = Math.max(box.minY, Math.min(box.maxY, py)), nz = Math.max(box.minZ, Math.min(box.maxZ, pz));
            double dx = px - nx, dy = py - ny, dz = pz - nz, d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= r * r) continue;
            touched[k] = true;
            if (d2 > 1e-10) {
                double d = Math.sqrt(d2), s = (r - d) / d;
                at[i] += (float) (dx * s);
                at[i + 1] += (float) (dy * s);
                at[i + 2] += (float) (dz * s);
                continue;
            }
            double up = box.maxY - py, west = px - box.minX, east = box.maxX - px, north = pz - box.minZ, south = box.maxZ - pz, down = (py - box.minY) + 0.3;
            // A neighbouring block closes a side: going out there would only lead into the next one
            double best = up + (closed(px, box.maxY + 0.05, pz) ? 9 : 0);
            int way = 0;
            double[] out = {best, west + (closed(box.minX - 0.05, py, pz) ? 9 : 0), east + (closed(box.maxX + 0.05, py, pz) ? 9 : 0),
                north + (closed(px, py, box.minZ - 0.05) ? 9 : 0), south + (closed(px, py, box.maxZ + 0.05) ? 9 : 0), down + 9};
            for (int n = 1; n < 6; n++) {
                if (out[n] < best - 1e-6) {
                    best = out[n];
                    way = n;
                }
            }
            switch (way) {
                case 0 -> at[i + 1] = (float) (box.maxY + r - oy);
                case 1 -> at[i] = (float) (box.minX - r - ox);
                case 2 -> at[i] = (float) (box.maxX + r - ox);
                case 3 -> at[i + 2] = (float) (box.minZ - r - oz);
                case 4 -> at[i + 2] = (float) (box.maxZ + r - oz);
                default -> at[i + 1] = (float) (box.minY - r - oy);
            }
        }
    }

    private boolean closed(double x, double y, double z) {
        for (AABB box : boxes) if (box.contains(x, y, z)) return true;
        return false;
    }

    /** Whether anything of it touched a block in the last step. */
    public boolean touches() {
        for (boolean t : touched) if (t) return true;
        return false;
    }

    public Vector3f point(int k, Vector3f out) {
        return out.set(at[k * 3], at[k * 3 + 1], at[k * 3 + 2]);
    }
}
