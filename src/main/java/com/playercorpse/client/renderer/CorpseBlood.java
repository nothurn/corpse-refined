package com.playercorpse.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.playercorpse.Fall;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;

/**
 * Stains around a torn corpse: a pool under each wound, splashes and single drops. They lie on the pixel grid of the blocks and are
 * cut off wherever there is no ground at their height.
 */
final class CorpseBlood {
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("playercorpse", "textures/entity/blood_ground.png");
   private static final int POOL = 32, SPLAT = 16, DROP = 8;
   private static Method crawlerSetting;
   private static boolean askedCrawler;

   private record Stain(double x, double y, double z, int size, int u, int v, int turn, float lift, float[] cells) {
   }

   private final List<Stain> stains = new ArrayList<>();

   CorpseBlood(Level level, Fall fall) {
      RandomSource random = RandomSource.create(fall.seed * 104729L + 5L);
      for (Fall.Body body : fall.bodies) {
         // The wound is where the first (or last) two corners of the trunk are
         int k = body.part == com.playercorpse.Ragdoll.Part.UPPER ? 2 : 0;
         double x = body.ox + (body.end[k * 3] + body.end[k * 3 + 3]) / 2.0;
         double y = body.oy + (body.end[k * 3 + 1] + body.end[k * 3 + 4]) / 2.0;
         double z = body.oz + (body.end[k * 3 + 2] + body.end[k * 3 + 5]) / 2.0;
         this.add(level, x, y, z, POOL, random);
         for (int i = 0; i < 2; i++) {
            this.add(level, x + spread(random, 1.0), y, z + spread(random, 1.0), SPLAT, random);
         }

         for (int i = 0; i < 6; i++) {
            this.add(level, x + spread(random, 1.7), y, z + spread(random, 1.7), DROP, random);
         }
      }

      this.add(level, fall.tearX, fall.tearY, fall.tearZ, SPLAT, random);
      for (int i = 0; i < 8; i++) {
         double out = spread(random, 2.4);
         this.add(level, fall.tearX + fall.ripX * out + spread(random, 0.7), fall.tearY, fall.tearZ + fall.ripZ * out + spread(random, 0.7), DROP, random);
      }
   }

   private static double spread(RandomSource random, double far) {
      return (random.nextDouble() + random.nextDouble() - 1.0) * far;
   }

   /** The switch for blood belongs to The Crooked Crawler; without it nobody is torn. */
   static boolean on() {
      if (!askedCrawler) {
         askedCrawler = true;
         if (ModList.get().isLoaded("crookedcrawler")) {
            try {
               crawlerSetting = Class.forName("com.nothurn.crookedcrawler.client.CrawlerBlood").getMethod("on");
            } catch (ReflectiveOperationException | LinkageError e) {
               crawlerSetting = null;
            }
         }
      }

      try {
         return crawlerSetting == null || (Boolean)crawlerSetting.invoke(null);
      } catch (ReflectiveOperationException e) {
         return true;
      }
   }

   private void add(Level level, double cx, double y, double cz, int size, RandomSource random) {
      int shape = random.nextInt(size == POOL ? 3 : size == SPLAT ? 8 : 16), turn = random.nextInt(8);
      double ground = ground(level, cx, y + 0.4, cz, 3.5);
      if (Double.isNaN(ground)) {
         return;
      }

      double half = size / 32.0;
      double x = Math.round((cx - half) * 16.0) / 16.0, z = Math.round((cz - half) * 16.0) / 16.0;
      int u = size == POOL ? shape * 32 : size == SPLAT ? 96 + (shape & 1) * 16 : 96 + (shape & 3) * 8;
      int v = size == POOL ? 160 : size == SPLAT ? (shape >> 1) * 16 : 64 + (shape >> 2) * 8;
      this.stains.add(new Stain(x, ground, z, size, u, v, turn, 0.006F + this.stains.size() % 12 * 0.0011F, cells(level, x, ground, z, size)));
   }

   /** Parts of the stain (in pixels: a0, b0, a1, b1) that really have ground below them. */
   private static float[] cells(Level level, double x, double y, double z, int size) {
      List<Float> out = new ArrayList<>();
      double x1 = x + size / 16.0, z1 = z + size / 16.0;
      for (double cx = Math.floor(x * 2) / 2; cx < x1 - 1.0E-6; cx += 0.5) {
         for (double cz = Math.floor(z * 2) / 2; cz < z1 - 1.0E-6; cz += 0.5) {
            double xa = Math.max(cx, x), xb = Math.min(cx + 0.5, x1), za = Math.max(cz, z), zb = Math.min(cz + 0.5, z1);
            double here = ground(level, cx + 0.25, y + 0.2, cz + 0.25, 0.4);
            if (xb - xa > 1.0E-4 && zb - za > 1.0E-4 && !Double.isNaN(here) && Math.abs(here - y) < 0.06) {
               out.add((float)((xa - x) * 16));
               out.add((float)((za - z) * 16));
               out.add((float)((xb - x) * 16));
               out.add((float)((zb - z) * 16));
            }
         }
      }

      float[] a = new float[out.size()];
      for (int i = 0; i < a.length; i++) {
         a[i] = out.get(i);
      }

      return a;
   }

   /** Height of the first ground below a point, not a number if there is none within {@code drop}. */
   private static double ground(Level level, double x, double y, double z, double drop) {
      BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
      for (int by = Mth.floor(y); by >= Mth.floor(y - drop); by--) {
         at.set(Mth.floor(x), by, Mth.floor(z));
         VoxelShape shape = Fall.ground(level, level.getBlockState(at), at);
         double best = Double.NaN;
         for (AABB box : shape.toAabbs()) {
            double fx = x - at.getX(), fz = z - at.getZ(), top = by + box.maxY;
            if (fx >= box.minX && fx <= box.maxX && fz >= box.minZ && fz <= box.maxZ && top <= y && top >= y - drop && !(top <= best)) {
               best = top;
            }
         }

         if (!Double.isNaN(best)) {
            return best;
         }
      }

      return Double.NaN;
   }

   /** @param from the point of the world where the pose has its origin */
   void render(Level level, PoseStack.Pose pose, MultiBufferSource buffers, Vec3 from, float strength) {
      VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
      int color = (int)(Mth.clamp(strength, 0.0F, 1.0F) * 255.0F) << 24 | 0xA8BDBD;
      for (Stain s : this.stains) {
         float y = (float)(s.y - from.y) + s.lift;
         for (int i = 0; i < s.cells.length; i += 4) {
            float a0 = s.cells[i], b0 = s.cells[i + 1], a1 = s.cells[i + 2], b1 = s.cells[i + 3];
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(s.x + (a0 + a1) / 32.0, s.y + 0.1, s.z + (b0 + b1) / 32.0));
            corner(pose, vc, s, from, y, color, light, a0, b1);
            corner(pose, vc, s, from, y, color, light, a1, b1);
            corner(pose, vc, s, from, y, color, light, a1, b0);
            corner(pose, vc, s, from, y, color, light, a0, b0);
         }
      }
   }

   private static void corner(PoseStack.Pose pose, VertexConsumer vc, Stain s, Vec3 from, float y, int color, int light, float a, float b) {
      float ta = (s.turn & 4) != 0 ? s.size - a : a, tb = b;
      for (int k = s.turn & 3; k > 0; k--) {
         float t = ta;
         ta = tb;
         tb = s.size - t;
      }

      vc.addVertex(pose, (float)(s.x - from.x) + a / 16.0F, y, (float)(s.z - from.z) + b / 16.0F)
         .setColor(color).setUv((s.u + ta) / 128.0F, (s.v + tb) / 192.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
   }
}
