package com.playercorpse.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Torn edges and wounds. Every measure is in model pixels (1/16 block) and every texture pixel is exactly one of them, like on vanilla
 * mobs. Skin and clothes do not end in a straight line: each pixel column is torn at its own length, and what is missing on one half
 * still hangs on the other. The same drawing as in The Crooked Crawler, so a body looks the same in both mods.
 */
final class CorpseGore {
    static final ResourceLocation TEXTURE =
        ResourceLocation.fromNamespaceAndPath("playercorpse", "textures/entity/gore.png");
    private static final float P = 1f / 16f, T = 1f / 64f;
    /** The clean part of a half ends this many pixels before the tear; from there on it is torn. */
    static final int MARGIN = 2;

    /** Cross sections in the texture: u, v, width, height, 1 = the spine is in the first row. */
    static final int[] CUT_PERSON = {0, 0, 8, 4, 0};
    static final int[] CUT_BROAD = {0, 4, 8, 6, 0};
    static final int[] CUT_COW = {8, 0, 12, 10, 1};
    static final int[] CUT_PIG = {20, 0, 10, 8, 1};
    static final int[] CUT_HORSE = {30, 0, 10, 10, 1};
    static final int[] CUT_SMALL = {40, 0, 6, 6, 1};
    private static final int[] CUT_PLAIN = {32, 24, 8, 8, 1};

    private CorpseGore() {
    }

    static void emitQuad(
        PoseStack.Pose pose, VertexConsumer vc, int light, int argb,
        float x0, float y0, float z0, float u0, float v0,
        float x1, float y1, float z1, float u1, float v1,
        float x2, float y2, float z2, float u2, float v2,
        float x3, float y3, float z3, float u3, float v3,
        float nx, float ny, float nz
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(argb).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(argb).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(argb).setUv(u2, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(argb).setUv(u3, v3).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    private static int hash(int x) {
        x ^= x >>> 16;
        x *= 0x7FEB352D;
        x ^= x >>> 15;
        x *= 0x846CA68B;
        return x ^ (x >>> 16);
    }

    private static float rnd(int seed, int i) {
        return (hash(seed * 31 + i * 0x9E3779B9) & 0xFFFF) / 65535f;
    }

    /** Where column {@code i} tears, -2..2 pixels around the middle: slow waves with single threads sticking out. */
    private static int jag(int seed, int i) {
        float f = i / 3f;
        int k = Mth.floor(f);
        float wave = Mth.lerp(f - k, rnd(seed, k), rnd(seed, k + 1)) * 3.4f - 1.7f;
        float thread = rnd(seed + 77, i);
        return Mth.clamp(Math.round(wave + (thread > 0.82f ? 1.3f : thread < 0.18f ? -1.3f : 0f)), -2, 2);
    }

    /**
     * Half of a vanilla trunk box, torn across at texture row {@code tear} of {@code rows}. The torn part follows the texture, so what is
     * missing on one half still hangs on the other.
     *
     * @param cut   where the tear lies along {@code up}, in pixels
     * @param up    from the lower half to the upper half
     * @param front the side that carries the front of the texture
     */
    static void trunk(PoseStack.Pose pose, VertexConsumer vc, int light, int argb, float cut, Vector3f up, Vector3f front,
                              int w, int d, float inflate, int u, int v, int tear, int rows, float tw, float th, boolean upper, int tearSeed) {
        float hw = (w * 0.5f + inflate) * P, hd = (d * 0.5f + inflate) * P;
        float dir = upper ? 1f : -1f;
        int m = MARGIN;
        float near = (cut + m * dir) * P;
        float far = (cut + ((upper ? tear : rows - tear) + inflate) * dir) * P;
        float vNear = v + d + (upper ? tear - m : tear + m);
        float vFar = v + d + (upper ? 0 : rows);
        // front, back, right (-X), left (+X): start corner, direction along the side, first texture column
        float[][] sides = {
            {-hw, hd, 1f, 0f, u + d, w, 0f, 1f},
            {hw, -hd, -1f, 0f, u + d + w + d, w, 0f, -1f},
            {-hw, -hd, 0f, 1f, u, d, -1f, 0f},
            {hw, hd, 0f, -1f, u + d + w, d, 1f, 0f}
        };
        for (int i = 0; i < 4; i++) {
            float[] q = sides[i];
            int n = (int) q[5];
            float stretch = (n + 2f * inflate) / n;
            float ex = q[2], ey = front.y * q[3], ez = front.z * q[3];
            float sx = q[0], sy = front.y * q[1], sz = front.z * q[1];
            float l = n * stretch * P;
            float nx = q[6], ny = front.y * q[7], nz = front.z * q[7];
            float ax = sx + up.x * near, ay = sy + up.y * near, az = sz + up.z * near;
            float bx = sx + up.x * far, by = sy + up.y * far, bz = sz + up.z * far;
            float u0 = q[4] / tw, u1 = (q[4] + n) / tw;
            emitQuad(pose, vc, light, argb,
                bx, by, bz, u0, vFar / th, bx + ex * l, by + ey * l, bz + ez * l, u1, vFar / th,
                ax + ex * l, ay + ey * l, az + ez * l, u1, vNear / th, ax, ay, az, u0, vNear / th, nx, ny, nz);
            tornSide(pose, vc, light, argb, ax, ay, az, ex, ey, ez, -up.x * dir, -up.y * dir, -up.z * dir,
                n, stretch, q[4], 1f, vNear, dir, tw, th, tearSeed, i * 40, upper, nx, ny, nz);
        }
        float uc = (upper ? u + d : u + d + w) / tw, uw = w / tw;
        float ox = up.x * far, oy = up.y * far, oz = up.z * far;
        float fy = front.y * hd, fz = front.z * hd;
        emitQuad(pose, vc, light, argb,
            ox - hw, oy - fy, oz - fz, uc, v / th, ox + hw, oy - fy, oz - fz, uc + uw, v / th,
            ox + hw, oy + fy, oz + fz, uc + uw, (v + d) / th, ox - hw, oy + fy, oz + fz, uc, (v + d) / th, up.x * dir, up.y * dir, up.z * dir);
    }

    /**
     * One torn side of a body.
     *
     * @param ox       first corner on the line where the clean part ends; {@code e} runs along the side, {@code d} towards the tear
     * @param u        texture pixel of the first column, {@code v} of the first row; {@code du, dv} are 1 or -1
     * @param upper    which half: lengths of both halves add up exactly
     */
    static void tornSide(PoseStack.Pose pose, VertexConsumer vc, int light, int argb,
                         float ox, float oy, float oz, float ex, float ey, float ez, float dx, float dy, float dz,
                         int n, float stretch, float u, float du, float v, float dv, float texW, float texH,
                         int seed, int first, boolean upper, float nx, float ny, float nz) {
        for (int i = 0; i < n; i++) {
            int len = MARGIN + (upper ? jag(seed, first + i) : -jag(seed, first + i));
            if (len <= 0) continue;
            float a = i * stretch * P, b = (i + 1) * stretch * P, l = len * P;
            float u0 = (u + du * i) / texW, u1 = (u + du * (i + 1)) / texW, v0 = v / texH, v1 = (v + dv * len) / texH;
            emitQuad(pose, vc, light, argb,
                ox + ex * a, oy + ey * a, oz + ez * a, u0, v0,
                ox + ex * b, oy + ey * b, oz + ez * b, u1, v0,
                ox + ex * b + dx * l, oy + ey * b + dy * l, oz + ez * b + dz * l, u1, v1,
                ox + ex * a + dx * l, oy + ey * a + dy * l, oz + ez * a + dz * l, u0, v1,
                nx, ny, nz);
        }
    }

    /**
     * The wound itself: cross section, flesh shreds around it, spine and hanging strings.
     *
     * @param o     middle of the tear plane; {@code n} points out of the body, {@code w} across it, {@code s} towards the spine
     * @param width size of the body there, in pixels
     * @param hang  direction loose parts hang to, in the same space
     */
    static void wound(PoseStack.Pose pose, VertexConsumer vc, int light, int[] cut, float width, float height,
                      Vector3f o, Vector3f n, Vector3f w, Vector3f s, boolean upper, int seed, Vector3f hang, boolean blood) {
        int[] c = blood ? cut : CUT_PLAIN;
        float hw = width * 0.5f * P, hh = height * 0.5f * P;
        float in = 0.6f * P;
        float top = c[4] == 1 ? c[1] : c[1] + c[3], bottom = c[4] == 1 ? c[1] + c[3] : c[1];
        face(pose, vc, light, o, n, w, s, hw - 0.01f * P, hh - 0.01f * P, -in, c[0] * T, top * T, (c[0] + c[2]) * T, bottom * T);
        if (!blood) return;   // only the plain dark cut

        // Shreds of flesh just inside the skin, on all four sides
        int iw = Math.round(width), ih = Math.round(height);
        float back = -MARGIN * P;
        shreds(pose, vc, light, o, n, w, s, -hw, hh, 1, 0, iw, width / iw, back, seed + 5, 0);
        shreds(pose, vc, light, o, n, w, s, -hw, -hh, 1, 0, iw, width / iw, back, seed + 5, 40);
        shreds(pose, vc, light, o, n, w, s, -hw, -hh, 0, 1, ih, height / ih, back, seed + 5, 80);
        shreds(pose, vc, light, o, n, w, s, hw, -hh, 0, 1, ih, height / ih, back, seed + 5, 120);

        bones(pose, vc, light, o, n, w, s, hw, hh, width, height, upper, seed);

        // Loose strings: they leave the wound straight and then hang down
        int strings = upper ? 3 : 2;
        Vector3f at = new Vector3f(), next = new Vector3f(), dir = new Vector3f();
        for (int i = 0; i < strings; i++) {
            at.set(o).fma((rnd(seed, 80 + i) - 0.5f) * hw * 1.1f, w).fma((rnd(seed, 90 + i) - 0.6f) * hh * 0.9f, s).fma(-in, n);
            int parts = 3 + (int) (rnd(seed, 100 + i) * (upper ? 3 : 2));
            boolean thick = i == 0;
            float r = (thick ? 0.75f : 0.5f) * P;
            for (int k = 0; k < parts; k++) {
                float bend = Mth.clamp(k / 2.2f, 0f, 1f);
                dir.set(n).lerp(hang, bend).fma((rnd(seed, 110 + i * 7 + k) - 0.5f) * 0.5f, w);
                if (dir.lengthSquared() < 1e-4f) dir.set(n);
                dir.normalize();
                float len = (thick ? 1.6f : 1.4f) * P;
                next.set(at).fma(len, dir);
                float rr = k == parts - 1 ? r * 0.7f : r;
                string(pose, vc, light, at, next, rr, thick ? 28 : 24, 24 + (k * 2 + i * 3) % 12, thick ? 3 : 2);
                at.set(next);
            }
        }
    }

    /** Spine and ribs: the upper half keeps a dangling piece of the spine and the lowest ribs, the lower one a stump of two vertebrae. */
    static void bones(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f o, Vector3f n, Vector3f w, Vector3f s,
                      float hw, float hh, float width, float height, boolean upper, int seed) {
        float k = width < 8f ? 0.75f : 1f;
        float sh = hh - Math.min(1.7f, height * 0.24f) * P;
        int count = upper ? 5 : 2;
        float sway = (rnd(seed, 61) - 0.5f) * 0.9f;
        for (int i = 0; i < count; i++) {
            float bend = i * i * 0.13f;
            vertebra(pose, vc, light, o, n, w, s, sway * bend * P, sh - (upper ? bend * 0.8f : 0f) * P, (i * 2.05f - 0.8f) * k * P, k, i > 0, i == count - 1, i);
        }
        if (!upper || width < 8f) {
            return;
        }
        // Two pairs of ribs run from the spine round to the front; the lower pair is broken off at different places
        float ra = hw - 0.75f * P, rb = hh - 0.75f * P;
        for (int pair = 0; pair < 2; pair++) {
            for (int side = -1; side <= 1; side += 2) {
                float whole = pair == 0 ? 1f : 0.26f + 0.24f * rnd(seed, 64 + side);
                int parts = Math.round((width + height) * 0.75f * whole);
                float all = (width + height) * 0.75f;
                for (int i = 0; i <= parts; i++) {
                    float turn = Mth.lerp(i / all, 1.25f, -1.35f);
                    float a = side * ra * Math.min(1f, 1.25f * Mth.cos(turn)), b = rb * Mth.sin(turn);
                    float c = (0.5f + pair * 2.2f + 1.3f * (i / all)) * P, r = 0.52f * P;
                    boolean broken = i == parts && pair == 1;
                    box(pose, vc, light, o, n, w, s, a - r, a + r, b - r, b + r, c - r, c + r, broken ? 8 : 0, broken ? 28 : 32, i);
                }
            }
        }
    }

    /** One vertebra around {@code a, b}: a drum, the two wings and the spike behind it, and the disc to the next one. */
    private static void vertebra(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f o, Vector3f n, Vector3f w, Vector3f s,
                                 float a, float b, float c, float k, boolean wings, boolean last, int shift) {
        float q = k * P;
        box(pose, vc, light, o, n, w, s, a - 1.05f * q, a + 1.05f * q, b - 0.95f * q, b + 0.85f * q, c, c + 1.55f * q, last ? 8 : 0, last ? 27 : 36, shift % 2);
        if (!last) box(pose, vc, light, o, n, w, s, a - 0.7f * q, a + 0.7f * q, b - 0.6f * q, b + 0.6f * q, c + 1.55f * q, c + 2.05f * q, 16, 24, 2);
        if (wings) {
            box(pose, vc, light, o, n, w, s, a - 2.35f * q, a + 2.35f * q, b + 0.35f * q, b + 1.05f * q, c + 0.4f * q, c + 1.1f * q, 4, 32, shift);
            box(pose, vc, light, o, n, w, s, a - 0.4f * q, a + 0.4f * q, b + 0.85f * q, b + 2.15f * q, c + 0.5f * q, c + 1.35f * q, 4, 36, shift);
        }
    }

    private static void shreds(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f o, Vector3f n, Vector3f w, Vector3f s,
                               float a0, float b0, int da, int db, int count, float stretch, float back, int seed, int first) {
        float inset = 0.14f * P;
        float a = a0 - Math.signum(a0) * inset * (da == 0 ? 1 : 0), b = b0 - Math.signum(b0) * inset * (db == 0 ? 1 : 0);
        for (int i = 0; i < count; i++) {
            int len = 2 + Math.round(rnd(seed, first + i) * 2.6f);
            float a1 = a + da * i * stretch * P, b1 = b + db * i * stretch * P;
            float a2 = a1 + da * stretch * P, b2 = b1 + db * stretch * P;
            float end = back + len * P;
            int u = (first + i * 3) & 31;
            Vector3f p0 = point(o, n, w, s, a1, b1, back), p1 = point(o, n, w, s, a2, b2, back),
                p2 = point(o, n, w, s, a2 * 0.985f, b2 * 0.985f, end), p3 = point(o, n, w, s, a1 * 0.985f, b1 * 0.985f, end);
            float nx = da == 0 ? w.x : s.x, ny = da == 0 ? w.y : s.y, nz = da == 0 ? w.z : s.z;
            emitQuad(pose, vc, light, -1,
                p0.x, p0.y, p0.z, u * T, 16 * T, p1.x, p1.y, p1.z, (u + 1) * T, 16 * T,
                p2.x, p2.y, p2.z, (u + 1) * T, (16 + len) * T, p3.x, p3.y, p3.z, u * T, (16 + len) * T, nx, ny, nz);
        }
    }

    private static Vector3f point(Vector3f o, Vector3f n, Vector3f w, Vector3f s, float a, float b, float c) {
        return new Vector3f(o).fma(a, w).fma(b, s).fma(c, n);
    }

    private static void face(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f o, Vector3f n, Vector3f w, Vector3f s,
                             float hw, float hh, float depth, float u0, float vSpine, float u1, float vFront) {
        Vector3f a = point(o, n, w, s, -hw, hh, depth), b = point(o, n, w, s, hw, hh, depth),
            c = point(o, n, w, s, hw, -hh, depth), d = point(o, n, w, s, -hw, -hh, depth);
        emitQuad(pose, vc, light, -1,
            a.x, a.y, a.z, u0, vSpine, b.x, b.y, b.z, u1, vSpine, c.x, c.y, c.z, u1, vFront, d.x, d.y, d.z, u0, vFront, n.x, n.y, n.z);
    }

    /** A small box in wound space; each side shows as many texture pixels as it is wide. */
    private static void box(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f o, Vector3f n, Vector3f w, Vector3f s,
                            float a0, float a1, float b0, float b1, float c0, float c1, int u, int v, int shift) {
        float da = Math.min(v == 32 && u == 0 ? 8f : 4f, Math.max(1f, (a1 - a0) * 16f)) * T, db = Math.min(4f, Math.max(1f, (b1 - b0) * 16f)) * T,
            dc = Math.min(4f, Math.max(1f, (c1 - c0) * 16f)) * T;
        float us = (u + shift % 4) * T, vs = v * T;
        quad(pose, vc, light, o, n, w, s, a0, b1, c0, a1, b1, c0, a1, b1, c1, a0, b1, c1, us, vs, da, dc, s, 1);
        quad(pose, vc, light, o, n, w, s, a0, b0, c0, a1, b0, c0, a1, b0, c1, a0, b0, c1, us, vs, da, dc, s, -1);
        quad(pose, vc, light, o, n, w, s, a0, b0, c0, a0, b1, c0, a0, b1, c1, a0, b0, c1, us, vs, db, dc, w, -1);
        quad(pose, vc, light, o, n, w, s, a1, b0, c0, a1, b1, c0, a1, b1, c1, a1, b0, c1, us, vs, db, dc, w, 1);
        quad(pose, vc, light, o, n, w, s, a0, b0, c1, a1, b0, c1, a1, b1, c1, a0, b1, c1, us, vs, da, db, n, 1);
        quad(pose, vc, light, o, n, w, s, a0, b0, c0, a1, b0, c0, a1, b1, c0, a0, b1, c0, us, vs, da, db, n, -1);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f o, Vector3f n, Vector3f w, Vector3f s,
                             float a0, float b0, float c0, float a1, float b1, float c1, float a2, float b2, float c2, float a3, float b3, float c3,
                             float u, float v, float du, float dv, Vector3f normal, float sign) {
        Vector3f p0 = point(o, n, w, s, a0, b0, c0), p1 = point(o, n, w, s, a1, b1, c1), p2 = point(o, n, w, s, a2, b2, c2), p3 = point(o, n, w, s, a3, b3, c3);
        emitQuad(pose, vc, light, -1,
            p0.x, p0.y, p0.z, u, v, p1.x, p1.y, p1.z, u + du, v, p2.x, p2.y, p2.z, u + du, v + dv, p3.x, p3.y, p3.z, u, v + dv,
            normal.x * sign, normal.y * sign, normal.z * sign);
    }

    /** A four sided piece of string from {@code a} to {@code b}. */
    static void string(PoseStack.Pose pose, VertexConsumer vc, int light, Vector3f a, Vector3f b, float r, int u, int v, int texWidth) {
        Vector3f d = new Vector3f(b).sub(a);
        float len = d.length();
        if (len < 1e-5f) return;
        d.div(len);
        Vector3f x = Math.abs(d.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        x.cross(d).normalize();
        Vector3f y = new Vector3f(d).cross(x).normalize();
        float u0 = u * T, u1 = (u + texWidth) * T, v0 = v * T, v1 = (v + Mth.clamp(len * 16f, 1f, 4f)) * T;
        for (int k = 0; k < 4; k++) {
            Vector3f p = k == 0 ? x : k == 1 ? y : k == 2 ? new Vector3f(x).negate() : new Vector3f(y).negate();
            Vector3f q = k == 0 ? y : k == 1 ? new Vector3f(x).negate() : k == 2 ? new Vector3f(y).negate() : x;
            float ax = (p.x - q.x) * r, ay = (p.y - q.y) * r, az = (p.z - q.z) * r;
            float bx = (p.x + q.x) * r, by = (p.y + q.y) * r, bz = (p.z + q.z) * r;
            emitQuad(pose, vc, light, -1,
                a.x + ax, a.y + ay, a.z + az, u0, v0, a.x + bx, a.y + by, a.z + bz, u1, v0,
                b.x + bx, b.y + by, b.z + bz, u1, v1, b.x + ax, b.y + ay, b.z + az, u0, v1, p.x, p.y, p.z);
        }
    }

    static final int RIB = 0, VERTEBRA = 1, FLESH = 2, THIGH = 3;

    /** Loose pieces lying around, flat on the ground. */
    static void piece(PoseStack.Pose pose, VertexConsumer vc, int light, int kind, int seed) {
        Vector3f o = new Vector3f(0, 0, 0), n = new Vector3f(0, 1, 0), w = new Vector3f(1, 0, 0), s = new Vector3f(0, 0, 1);
        if (kind == RIB) {
            // Head with a small knob, then a long bow that gets thinner; every second one is broken off
            int parts = (seed & 1) == 0 ? 10 : 7;
            box(pose, vc, light, o, n, w, s, -5.3f * P, -4.1f * P, -0.9f * P, 0.5f * P, 0, 1.25f * P, 0, 36, 0);
            for (int i = 0; i < parts; i++) {
                float a = -4.4f + i * 0.92f, b = 3.4f * (1f - (a * a) / 21f), r = 0.62f - 0.022f * i;
                boolean end = i == parts - 1;
                box(pose, vc, light, o, n, w, s, (a - 0.55f) * P, (a + 0.55f) * P, (b - r) * P, (b + r) * P, 0, 2f * r * 0.8f * P,
                    end ? 8 : 0, end ? 28 : 32, i);
            }
        } else if (kind == VERTEBRA) {
            box(pose, vc, light, o, n, w, s, -1.35f * P, 1.35f * P, -2.2f * P, 0.1f * P, 0, 1.7f * P, 0, 36, seed & 1);
            box(pose, vc, light, o, n, w, s, -0.55f * P, 0.55f * P, 0.05f * P, 0.95f * P, 0, 0.5f * P, 16, 28, 0);
            box(pose, vc, light, o, n, w, s, -1.35f * P, -0.55f * P, 0.05f * P, 1.7f * P, 0.05f * P, 1.35f * P, 4, 32, 0);
            box(pose, vc, light, o, n, w, s, 0.55f * P, 1.35f * P, 0.05f * P, 1.7f * P, 0.05f * P, 1.35f * P, 4, 32, 1);
            box(pose, vc, light, o, n, w, s, -0.55f * P, 0.55f * P, 0.95f * P, 1.7f * P, 0.05f * P, 1.35f * P, 4, 36, 0);
            box(pose, vc, light, o, n, w, s, -3.1f * P, -1.35f * P, 0.7f * P, 1.6f * P, 0.4f * P, 1.1f * P, 4, 32, 2);
            box(pose, vc, light, o, n, w, s, 1.35f * P, 3.1f * P, 0.7f * P, 1.6f * P, 0.4f * P, 1.1f * P, 4, 32, 3);
            box(pose, vc, light, o, n, w, s, -0.45f * P, 0.45f * P, 1.7f * P, 3.6f * P, 0.4f * P, 1.15f * P, 4, 36, 1);
        } else if (kind == THIGH) {
            // Ball on a slanted neck, a long shaft, two rounded knuckles at the knee
            box(pose, vc, light, o, n, w, s, -3.4f * P, 3.2f * P, -0.62f * P, 0.62f * P, 0.25f * P, 1.45f * P, 0, 32, 0);
            box(pose, vc, light, o, n, w, s, -4.5f * P, -3.3f * P, -0.95f * P, 0.75f * P, 0.15f * P, 1.6f * P, 0, 36, 0);
            box(pose, vc, light, o, n, w, s, -5.0f * P, -3.9f * P, 0.6f * P, 1.5f * P, 0.3f * P, 1.35f * P, 4, 32, 0);
            box(pose, vc, light, o, n, w, s, -5.7f * P, -4.1f * P, 1.3f * P, 2.9f * P, 0.05f * P, 1.65f * P, 0, 36, 1);
            box(pose, vc, light, o, n, w, s, 3.0f * P, 5.0f * P, -1.65f * P, -0.2f * P, 0, 1.75f * P, 0, 36, 0);
            box(pose, vc, light, o, n, w, s, 3.0f * P, 5.0f * P, 0.2f * P, 1.65f * P, 0, 1.75f * P, 0, 36, 1);
            box(pose, vc, light, o, n, w, s, 3.0f * P, 4.5f * P, -0.3f * P, 0.3f * P, 0.1f * P, 1.4f * P, 4, 36, 0);
        } else {
            box(pose, vc, light, o, n, w, s, -1.6f * P, 1.4f * P, -1f * P, 1f * P, 0, 1f * P, 16, 24, seed & 3);
            box(pose, vc, light, o, n, w, s, -0.6f * P, 1.4f * P, -1.8f * P, -0.2f * P, 0, 1.5f * P, 16, 28, seed & 1);
            box(pose, vc, light, o, n, w, s, 0.8f * P, 2.2f * P, 0f, 1.2f * P, 0, 0.6f * P, 16, 26, 2);
        }
    }
}
