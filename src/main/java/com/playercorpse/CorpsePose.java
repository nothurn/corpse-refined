package com.playercorpse;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The ways a player's body can begin to fall. */
public final class CorpsePose {
   /** Written by The Crooked Crawler onto the player it has just torn: the finished {@link Fall} of both halves. */
   public static final String FROM_CRAWLER = "crookedcrawler_bisected_fall";
   private static final double FARTHEST_DROP = 5.0;

   private CorpsePose() {
   }

   /** A player falls over: from the pose they stood in, with their own speed and the push of what killed them. */
   public static Fall collapse(Level level, Vec3 feet, float yaw, boolean flat, Vec3 speed, @Nullable Vec3 push, RandomSource random, Vec3 safe) {
      return Fall.settle(level, falling(feet, yaw, flat, speed, push, random), 0, safe, at -> lootable(level, at, safe), safe, 0.0F, 0.0F, 0);
   }

   static Fall.Start falling(Vec3 feet, float yaw, boolean flat, Vec3 speed, @Nullable Vec3 push, RandomSource random) {
      Vector3f shove = push != null ? push.toVector3f() : new Vector3f(random.nextFloat() - 0.5F, 0.0F, random.nextFloat() - 0.5F);
      shove.y = 0.0F;
      if (shove.lengthSquared() > 1.0E-6F) {
         shove.normalize(push != null ? 1.6F + 1.4F * random.nextFloat() : 0.9F + 0.8F * random.nextFloat());
      }

      Vector3f own = speed.toVector3f().mul(20.0F);
      if (own.length() > 7.0F) {
         own.normalize(7.0F);
      }

      float turn = (random.nextFloat() - 0.5F) * 2.4F;
      // Arms and legs go their own ways, the trunk hardly does
      float[] loose = {0.5F, 0.5F, 0.5F, 0.5F, 1.6F, 6.0F, 6.0F, 4.0F, 4.0F};
      float[] jitter = new float[27];
      for (int i = 0; i < jitter.length; i++) {
         jitter[i] = (random.nextFloat() - 0.5F) * loose[i / 3];
      }

      // One leg gives way before the other: the hips turn over it
      float stride = (random.nextBoolean() ? 1.0F : -1.0F) * (0.8F + 1.6F * random.nextFloat());
      return slow -> {
         Ragdoll r = new Ragdoll(Ragdoll.Part.WHOLE, feet.x, feet.y, feet.z);
         Quaternionf stand = new Quaternionf().rotateY(-yaw * Mth.DEG_TO_RAD);
         Vector3f ahead = stand.transform(new Vector3f(0.0F, 0.0F, 1.0F));
         if (flat) {
            stand.rotateX(Mth.HALF_PI * 0.92F);
         }

         for (int k = 0; k < r.count; k++) {
            Vector3f p = stand.transform(r.standing(k));
            if (flat) {
               p.y += 0.25F;
            }

            // What is high up gets most of the push, the feet stay behind
            float high = flat ? 0.6F : Mth.clamp(p.y / 1.5F, 0.0F, 1.0F);
            float s = slow * high;
            float step = k == Ragdoll.WHOLE_FOOT_L ? slow * stride : k == Ragdoll.WHOLE_FOOT_R ? -slow * stride : 0.0F;
            r.put(
               k, p.x, p.y + 0.02F, p.z,
               slow * own.x + s * shove.x + s * turn * -p.z * 3 + slow * jitter[k * 3] + step * ahead.x, slow * own.y + slow * jitter[k * 3 + 1] * 0.5F,
               slow * own.z + s * shove.z + s * turn * p.x * 3 + slow * jitter[k * 3 + 2] + step * ahead.z
            );
         }

         return List.of(r);
      };
   }

   /** For bodies that were saved before there was a fall, and for servers that do not send one. */
   public static Fall lying(Level level, Vec3 at, float yaw, boolean torn, float ripX, float ripZ, int seed) {
      RandomSource random = RandomSource.create(seed * 31L + Mth.floor(at.x * 8) * 17L + Mth.floor(at.z * 8));
      float turn = random.nextFloat() * 0.8F - 0.4F, side = random.nextFloat() - 0.5F;
      float axis = torn ? (float)Math.atan2(-ripX, ripZ) * Mth.RAD_TO_DEG : yaw;
      return Fall.settle(level, slow -> {
         List<Ragdoll> all = new ArrayList<>();
         for (Ragdoll.Part part : torn ? new Ragdoll.Part[] {Ragdoll.Part.UPPER, Ragdoll.Part.LOWER} : new Ragdoll.Part[] {Ragdoll.Part.WHOLE}) {
            Ragdoll r = new Ragdoll(part, at.x, at.y, at.z);
            float away = part == Ragdoll.Part.LOWER ? 0.35F : part == Ragdoll.Part.UPPER ? -0.25F : 0.0F;
            Quaternionf q = new Quaternionf().rotateY(-axis * Mth.DEG_TO_RAD + (part == Ragdoll.Part.LOWER ? turn : -turn) * slow).rotateX(-Mth.HALF_PI * 0.9F).rotateY(side);
            for (int k = 0; k < r.count; k++) {
               Vector3f p = r.standing(k);
               p.y -= 0.9F;
               q.transform(p);
               r.put(k, p.x + (torn ? ripX * away : 0), p.y + 0.55F, p.z + (torn ? ripZ * away : 0), 0, 0, 0);
            }

            all.add(r);
         }

         return all;
      }, 0, at, middle -> lootable(level, middle, at), at.add(0.0, 0.3, 0.0), ripX, ripZ, seed);
   }

   /** The Crooked Crawler has already worked out how the halves fall. Only where nobody could get at the belongings they come to lie elsewhere. */
   public static Fall fromCrawler(Level level, CompoundTag fall, Vec3 safe, float ripX, float ripZ, int seed) {
      Fall pose = Fall.load(fall);
      if (pose != null && pose.torn() && pose.bodies.get(0).part == Ragdoll.Part.UPPER && pose.bodies.get(1).part == Ragdoll.Part.LOWER) {
         Fall.Body b = pose.bodies.get(0);
         if (lootable(level, Fall.middle(b.end, b.ox, b.oy, b.oz), safe)) {
            return pose;
         }
      }

      return lying(level, safe, 0.0F, true, ripX, ripZ, seed);
   }

   /** Belongings must stay within reach: not in lava, water or fire, and not far below. */
   private static boolean lootable(Level level, Vec3 at, Vec3 safe) {
      BlockPos pos = BlockPos.containing(at.x, at.y, at.z);
      BlockState state = level.getBlockState(pos);
      return at.y > level.getMinBuildHeight() && at.y > safe.y - FARTHEST_DROP && at.distanceToSqr(safe) < 64.0
         && state.getFluidState().isEmpty() && level.getFluidState(pos.below()).isEmpty() && !(state.getBlock() instanceof BaseFireBlock);
   }
}
