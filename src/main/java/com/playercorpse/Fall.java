package com.playercorpse;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

/**
 * How one dead body fell and where it came to lie. The server lets it fall once and remembers beginning and end; every client
 * plays the same fall and stops in exactly the same place. A torn body consists of two halves that fall on their own, and of
 * loose bones. This file is identical in The Crooked Crawler and in Corpse: Refined, which hand such a fall to each other as NBT.
 */
public final class Fall {
   public static final int STEPS_PER_TICK = 3;
   /** Kinds of loose pieces. */
   public static final int RIB = 0, VERTEBRA = 1, FLESH = 2, THIGH = 3;
   private static final int[] PIECES = {RIB, THIGH, FLESH, VERTEBRA, RIB, FLESH, VERTEBRA};

   public static final class Body {
      public final Ragdoll.Part part;
      public final double ox, oy, oz;
      private final float[] startAt, startBefore;
      public final float[] end;
      public final int steps;
      /** The claws still hold it for so many ticks. */
      public final int delay;
      @Nullable
      private Ragdoll live;
      private float[] now, last, driven;

      private Body(Ragdoll.Part part, double ox, double oy, double oz, float[] startAt, float[] startBefore, float[] end, int steps, int delay) {
         this.part = part;
         this.ox = ox;
         this.oy = oy;
         this.oz = oz;
         this.startAt = startAt;
         this.startBefore = startBefore;
         this.end = end;
         this.steps = steps;
         this.delay = delay;
      }

      private Ragdoll start() {
         Ragdoll r = new Ragdoll(this.part, this.ox, this.oy, this.oz);
         System.arraycopy(this.startAt, 0, r.at, 0, r.at.length);
         System.arraycopy(this.startBefore, 0, r.before, 0, r.before.length);
         return r;
      }

      private void tick(Level level, int age) {
         boolean first = this.now == null;
         this.last = this.now;
         this.now = this.at(level, Math.max(0, (age - this.delay) * STEPS_PER_TICK));
         if (first) {
            this.last = this.now;
         }
      }

      private float[] at(Level level, int want) {
         if (want >= this.steps) {
            this.live = null;
            return this.end;
         }

         if (this.live == null) {
            this.live = this.start();
         }

         Ragdoll.Blocks blocks = blocks(level, Double.NaN);
         while (this.live.steps < want && !this.live.resting) {
            this.live.step(blocks);
         }

         float[] shown = this.live.at.clone();
         // Blocks that changed meanwhile could lead it elsewhere; in the last moments it is brought to where the server has it
         float home = Mth.clamp(1.0F - (this.steps - want) / 18.0F, 0.0F, 1.0F);
         for (int i = 0; i < shown.length; i++) {
            shown[i] += (this.end[i] - shown[i]) * home;
         }

         return shown;
      }

      /** Someone else moves this body for the moment (the claws that hold it). Points in blocks from the origin; null lets go. */
      public void drive(@Nullable float[] points) {
         this.driven = points != null && points.length == this.end.length ? points : null;
      }

      public boolean isDriven() {
         return this.driven != null;
      }

      public Vector3f point(int k, float partialTick, Vector3f out) {
         if (this.driven != null) {
            return out.set(this.driven[k * 3], this.driven[k * 3 + 1], this.driven[k * 3 + 2]);
         }

         float[] a = this.last == null ? this.end : this.last, b = this.now == null ? this.end : this.now;
         return out.set(
            Mth.lerp(partialTick, a[k * 3], b[k * 3]), Mth.lerp(partialTick, a[k * 3 + 1], b[k * 3 + 1]), Mth.lerp(partialTick, a[k * 3 + 2], b[k * 3 + 2])
         );
      }

      }

   /** A loose bone or scrap: flies out of the wound and turns until it lies flat. */
   public static final class Piece {
      public final int kind;
      private final double ox, oy, oz;
      private final Ragdoll fly;
      private final float yaw, spinYaw, spinPitch, spinRoll;
      private final int landing;
      private float[] now, last;

      private Piece(int kind, Ragdoll fly, int landing, float yaw, float spinYaw, float spinPitch, float spinRoll) {
         this.kind = kind;
         this.fly = fly;
         this.landing = landing;
         this.ox = fly.ox;
         this.oy = fly.oy;
         this.oz = fly.oz;
         this.yaw = yaw;
         this.spinYaw = spinYaw;
         this.spinPitch = spinPitch;
         this.spinRoll = spinRoll;
         this.now = this.last = this.state();
      }

      private float[] state() {
         float left = Math.max(0, this.landing - this.fly.steps) * Ragdoll.STEP;
         return new float[] {this.fly.at[0], this.fly.at[1] - Ragdoll.PX, this.fly.at[2], this.yaw + this.spinYaw * left, this.spinPitch * left, this.spinRoll * left};
      }

      private void tick(Level level, int steps) {
         this.last = this.now;
         if (!this.fly.resting && this.fly.steps < steps) {
            Ragdoll.Blocks blocks = blocks(level, Double.NaN);
            while (!this.fly.resting && this.fly.steps < steps) {
               this.fly.step(blocks);
            }

            this.now = this.state();
         }
      }

      public double x(float partialTick) {
         return this.ox + Mth.lerp(partialTick, this.last[0], this.now[0]);
      }

      public double y(float partialTick) {
         return this.oy + Mth.lerp(partialTick, this.last[1], this.now[1]);
      }

      public double z(float partialTick) {
         return this.oz + Mth.lerp(partialTick, this.last[2], this.now[2]);
      }

      /** 0 yaw, 1 pitch, 2 roll in radians. */
      public float angle(int which, float partialTick) {
         return Mth.lerp(partialTick, this.last[3 + which], this.now[3 + which]);
      }

      public boolean gone(Level level) {
         return this.y(1.0F) < level.getMinBuildHeight();
      }
   }

   public final List<Body> bodies;
   /** Where it was torn, which way, and what decides about every edge of the wound. */
   public final double tearX, tearY, tearZ;
   public final float ripX, ripZ;
   public final int seed;
   @Nullable
   private List<Piece> pieces;

   private Fall(List<Body> bodies, double tearX, double tearY, double tearZ, float ripX, float ripZ, int seed) {
      this.bodies = bodies;
      this.tearX = tearX;
      this.tearY = tearY;
      this.tearZ = tearZ;
      this.ripX = ripX;
      this.ripZ = ripZ;
      this.seed = seed;
   }

   public boolean torn() {
      return this.bodies.size() == 2;
   }

   public void tick(Level level, int age) {
      for (Body body : this.bodies) {
         body.tick(level, age);
      }
   }

   public void tickPieces(Level level, int age) {
      boolean first = this.pieces == null;
      for (Piece piece : this.pieces(level)) {
         piece.tick(level, age * STEPS_PER_TICK);
         if (first) {
            piece.last = piece.now;
         }
      }
   }

   /** Loose bones of a torn body. They follow from the seed alone, so everyone finds them in the same place. */
   public List<Piece> pieces(Level level) {
      if (this.pieces == null) {
         this.pieces = new ArrayList<>();
         RandomSource random = RandomSource.create(this.seed * 7919L + 13L);
         Ragdoll.Blocks blocks = blocks(level, Double.NaN);
         for (int i = 0; this.torn() && i < PIECES.length; i++) {
            float out = ((i & 1) == 0 ? 1.0F : -1.0F) * (0.3F + 1.5F * random.nextFloat());
            float away = -0.5F + 1.9F * random.nextFloat();
            float up = 1.2F + 1.9F * random.nextFloat();
            Ragdoll fly = new Ragdoll(Ragdoll.Part.PIECE, this.tearX, this.tearY, this.tearZ), ahead = new Ragdoll(Ragdoll.Part.PIECE, this.tearX, this.tearY, this.tearZ);
            fly.put(0, 0, 0, 0, this.ripX * out - this.ripZ * away, up, this.ripZ * out + this.ripX * away);
            System.arraycopy(fly.at, 0, ahead.at, 0, 3);
            System.arraycopy(fly.before, 0, ahead.before, 0, 3);
            while (!ahead.resting && ahead.at[1] > -24.0F && !(ahead.touches() && ahead.steps > 6)) {
               ahead.step(blocks);
            }

            this.pieces.add(new Piece(PIECES[i], fly, ahead.steps, random.nextFloat() * Mth.TWO_PI,
               (random.nextFloat() - 0.5F) * 11.0F, (random.nextFloat() - 0.5F) * 14.0F, (random.nextFloat() - 0.5F) * 14.0F));
         }
      }

      return this.pieces;
   }

   /** What something lies on. One walks through a thin layer of snow, but bones and blood lie on top of it and not hidden below. */
   public static VoxelShape ground(BlockGetter level, BlockState state, BlockPos at) {
      return state.getBlock() instanceof SnowLayerBlock ? state.getShape(level, at) : state.getCollisionShape(level, at);
   }

   public static Ragdoll.Blocks blocks(Level level, double floor) {
      return (space, out) -> {
         BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
         for (int x = Mth.floor(space.minX); x <= Mth.floor(space.maxX); x++) {
            for (int z = Mth.floor(space.minZ); z <= Mth.floor(space.maxZ); z++) {
               // Fences and walls are higher than their block, so one more below
               for (int y = Mth.floor(space.minY) - 1; y <= Mth.floor(space.maxY); y++) {
                  at.set(x, y, z);
                  if (!level.isLoaded(at)) {
                     continue;
                  }

                  BlockState state = level.getBlockState(at);
                  if (state.isAir()) {
                     continue;
                  }

                  VoxelShape shape = ground(level, state, at);
                  if (!shape.isEmpty()) {
                     for (AABB box : shape.toAabbs()) {
                        out.add(box.move(x, y, z));
                     }
                  }
               }
            }
         }

         if (!Double.isNaN(floor)) {
            out.add(new AABB(space.minX - 1, floor - 8, space.minZ - 1, space.maxX + 1, floor, space.maxZ + 1));
         }
      };
   }

   public interface Start {
      /** Bodies ready to fall; {@code slow} 1 is their full swing, 0 none. */
      List<Ragdoll> make(float slow);
   }

   public interface Allowed {
      boolean at(Vec3 middle);
   }

   /**
    * Lets everything fall until it lies.
    *
    * @param allowed says whether the first body may come to lie there. If not it falls more gently, and at last onto a firm floor at {@code safe}
    */
   public static Fall settle(Level level, Start start, int delay, @Nullable Vec3 safe, Allowed allowed, Vec3 tear, float ripX, float ripZ, int seed) {
      for (int attempt = 0; ; attempt++) {
         boolean last = attempt == 2 || safe == null;
         double floor = attempt == 2 ? safe.y : Double.NaN;
         List<Body> done = new ArrayList<>();
         boolean good = true;
         for (Ragdoll r : start.make(attempt == 0 ? 1.0F : attempt == 1 ? 0.35F : 0.0F)) {
            double ox = attempt == 2 ? safe.x : r.ox, oy = attempt == 2 ? safe.y : r.oy, oz = attempt == 2 ? safe.z : r.oz;
            Ragdoll fall = new Ragdoll(r.part, ox, oy, oz);
            System.arraycopy(r.at, 0, fall.at, 0, r.at.length);
            System.arraycopy(r.before, 0, fall.before, 0, r.at.length);
            Ragdoll.Blocks blocks = blocks(level, floor);
            while (!fall.resting && oy + fall.at[1] > level.getMinBuildHeight() - 8) {
               fall.step(blocks);
            }

            good &= last || !done.isEmpty() || fall.resting && allowed.at(middle(fall.at, ox, oy, oz));
            done.add(new Body(r.part, ox, oy, oz, r.at.clone(), r.before.clone(), fall.at.clone(), fall.steps, delay));
         }

         if (good) {
            return new Fall(done, tear.x, tear.y, tear.z, ripX, ripZ, seed);
         }
      }
   }

   public static Vec3 middle(float[] at, double ox, double oy, double oz) {
      double x = 0, y = 0, z = 0;
      for (int k = 0; k < 4; k++) {
         x += at[k * 3] / 4.0;
         y += at[k * 3 + 1] / 4.0;
         z += at[k * 3 + 2] / 4.0;
      }

      return new Vec3(ox + x, oy + y, oz + z);
   }

   /** Where the trunk (of the upper half) lies in the end; the entity and its hitbox belong there. */
   public Vec3 restingPlace() {
      Body b = this.bodies.get(0);
      Vec3 m = middle(b.end, b.ox, b.oy, b.oz);
      return new Vec3(m.x, m.y - 2 * Ragdoll.PX, m.z);
   }

   /** The space the whole body, or its upper half, takes up in the end. */
   public AABB box() {
      Body b = this.bodies.get(0);
      AABB box = null;
      for (int k = 0; k < b.end.length; k += 3) {
         AABB point = new AABB(b.ox + b.end[k], b.oy + b.end[k + 1], b.oz + b.end[k + 2], b.ox + b.end[k], b.oy + b.end[k + 1], b.oz + b.end[k + 2]).inflate(0.13);
         box = box == null ? point : box.minmax(point);
      }

      return box;
   }

   public float restingYaw() {
      Body b = this.bodies.get(0);
      float x = b.end[0] + b.end[3] - b.end[6] - b.end[9], z = b.end[2] + b.end[5] - b.end[8] - b.end[11];
      return x * x + z * z < 1.0E-5F ? 0.0F : (float)Math.atan2(-x, z) * Mth.RAD_TO_DEG;
   }

   private static int[] bits(float[] f) {
      int[] out = new int[f.length];
      for (int i = 0; i < f.length; i++) {
         out[i] = Float.floatToIntBits(f[i]);
      }

      return out;
   }

   private static float[] floats(int[] bits) {
      float[] out = new float[bits.length];
      for (int i = 0; i < bits.length; i++) {
         out[i] = Float.intBitsToFloat(bits[i]);
         if (!Float.isFinite(out[i])) {
            return new float[0];
         }
      }

      return out;
   }

   public CompoundTag save() {
      ListTag list = new ListTag();
      for (Body b : this.bodies) {
         CompoundTag tag = new CompoundTag();
         tag.putByte("Part", (byte)b.part.ordinal());
         tag.putDouble("X", b.ox);
         tag.putDouble("Y", b.oy);
         tag.putDouble("Z", b.oz);
         tag.putIntArray("At", bits(b.startAt));
         tag.putIntArray("Before", bits(b.startBefore));
         tag.putIntArray("End", bits(b.end));
         tag.putInt("Steps", b.steps);
         tag.putInt("Delay", b.delay);
         list.add(tag);
      }

      CompoundTag all = new CompoundTag();
      all.put("Bodies", list);
      if (this.torn()) {
         all.putDouble("TearX", this.tearX);
         all.putDouble("TearY", this.tearY);
         all.putDouble("TearZ", this.tearZ);
         all.putFloat("RipX", this.ripX);
         all.putFloat("RipZ", this.ripZ);
         all.putInt("Seed", this.seed);
      }

      return all;
   }

   @Nullable
   public static Fall load(CompoundTag all) {
      List<Body> bodies = new ArrayList<>();
      for (Tag t : all.getList("Bodies", Tag.TAG_COMPOUND)) {
         CompoundTag tag = (CompoundTag)t;
         int part = tag.getByte("Part");
         if (part < 0 || part >= Ragdoll.Part.values().length) {
            return null;
         }

         Ragdoll.Part which = Ragdoll.Part.values()[part];
         int size = new Ragdoll(which, 0, 0, 0).at.length;
         float[] at = floats(tag.getIntArray("At")), before = floats(tag.getIntArray("Before")), end = floats(tag.getIntArray("End"));
         if (at.length != size || before.length != size || end.length != size) {
            return null;
         }

         bodies.add(new Body(which, tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"), at, before, end, Mth.clamp(tag.getInt("Steps"), 0, 720), tag.getInt("Delay")));
      }

      boolean whole = bodies.size() == 1 || bodies.size() == 2 && bodies.get(0).part == Ragdoll.Part.UPPER && bodies.get(1).part == Ragdoll.Part.LOWER;
      return !whole ? null
         : new Fall(bodies, all.getDouble("TearX"), all.getDouble("TearY"), all.getDouble("TearZ"), all.getFloat("RipX"), all.getFloat("RipZ"), all.getInt("Seed"));
   }
}
