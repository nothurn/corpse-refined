package com.playercorpse;

import com.playercorpse.entity.PlayerCorpseEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The dog of a player who died goes to the corpse, sits down next to it and looks at it until its owner comes back.
 * It remembers the place and not the corpse, so it also stays once only the grave is left.
 */
public final class GuardCorpseGoal extends Goal {
   private static final String PLACE = "playercorpse_guards";
   private static final String WORLD = "playercorpse_guards_in";
   private static final double CALL_DISTANCE = 32.0;
   private static final double OWNER_IS_BACK = 7.0;
   private static final double NEXT_TO_IT = 1.5;
   /** It sits down where it got to if the way is blocked. */
   private static final int GIVE_UP_TICKS = 300;
   private final Wolf dog;
   private Vec3 body = Vec3.ZERO;
   private Vec3 seat = Vec3.ZERO;
   private int walked;
   private int nextWhine;
   private boolean seated;

   public GuardCorpseGoal(Wolf dog) {
      this.dog = dog;
      this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
   }

   /** The closest dog that was running along. Dogs told to sit keep waiting where they are. */
   public static void call(ServerLevel level, ServerPlayer owner, PlayerCorpseEntity corpse) {
      UUID id = owner.getUUID();
      level.getEntitiesOfClass(
            Wolf.class,
            corpse.getBoundingBox().inflate(CALL_DISTANCE),
            wolf -> wolf.isAlive() && wolf.isTame() && id.equals(wolf.getOwnerUUID()) && !wolf.isOrderedToSit() && !wolf.isBaby() && !wolf.isLeashed() && !wolf.isPassenger()
         )
         .stream()
         .min(Comparator.comparingDouble(wolf -> wolf.distanceToSqr(corpse)))
         .ifPresent(wolf -> {
            CompoundTag data = wolf.getPersistentData();
            data.putLong(PLACE, corpse.blockPosition().asLong());
            data.putString(WORLD, level.dimension().location().toString());
         });
   }

   @Nullable
   private BlockPos place() {
      CompoundTag data = this.dog.getPersistentData();
      return data.contains(PLACE) && this.dog.level().dimension().location().equals(ResourceLocation.tryParse(data.getString(WORLD)))
         ? BlockPos.of(data.getLong(PLACE))
         : null;
   }

   private void forget() {
      this.dog.getPersistentData().remove(PLACE);
      this.dog.getPersistentData().remove(WORLD);
   }

   @Override
   public boolean canUse() {
      BlockPos place = this.place();
      if (place == null || !PlayerCorpseConfig.LOYAL_DOG_ENABLED.get() || !this.dog.isTame()) {
         return false;
      }

      if (this.dog.isOrderedToSit() || this.ownerIsBack()) {
         this.forget();
         return false;
      }

      // It still defends itself and comes back afterwards
      return this.dog.getTarget() == null && !this.dog.isPassenger() && !this.dog.isLeashed();
   }

   private boolean ownerIsBack() {
      LivingEntity owner = this.dog.getOwner();
      return owner != null && owner.isAlive() && !owner.isSpectator() && this.dog.distanceToSqr(owner) < OWNER_IS_BACK * OWNER_IS_BACK;
   }

   @Override
   public void start() {
      BlockPos place = this.place();
      if (place == null) {
         return;
      }

      this.body = this.dog.level()
         .getEntitiesOfClass(PlayerCorpseEntity.class, new AABB(place).inflate(2.0))
         .stream()
         .min(Comparator.comparingDouble(corpse -> corpse.distanceToSqr(place.getCenter())))
         .map(corpse -> corpse.getBoundingBox().getCenter())
         .orElse(Vec3.atBottomCenterOf(place));
      Vec3 dry = this.findSeat();
      if (dry == null) {
         // Out at sea there is nowhere to sit
         this.forget();
         return;
      }

      this.seat = dry;
      this.walked = 0;
      this.seated = false;
      this.nextWhine = this.adjustedTickDelay(200 + this.dog.getRandom().nextInt(400));
   }

   /** A free place beside the body on firm ground, the closest one it can walk to. If the way is not known yet, simply the closest. */
   @Nullable
   private Vec3 findSeat() {
      List<Vec3> free = new ArrayList<>();
      for (int i = 0; i < 8; i++) {
         double angle = i * Math.PI / 4.0;
         BlockPos beside = BlockPos.containing(this.body.x + Math.cos(angle) * 1.6, this.body.y, this.body.z + Math.sin(angle) * 1.6);
         for (BlockPos pos : new BlockPos[]{beside, beside.below(), beside.above()}) {
            Vec3 spot = Vec3.atBottomCenterOf(pos);
            if (this.dog.level().getBlockState(pos.below()).isFaceSturdy(this.dog.level(), pos.below(), Direction.UP)
               && this.dog.level().getFluidState(pos).isEmpty()
               && this.dog.level().noCollision(this.dog, this.dog.getBoundingBox().move(spot.subtract(this.dog.position())))) {
               free.add(spot);
               break;
            }
         }
      }

      free.sort(Comparator.comparingDouble(this.dog::distanceToSqr));
      for (Vec3 spot : free) {
         if (canReach(this.pathTo(spot))) {
            return spot;
         }
      }

      return free.isEmpty() ? null : free.getFirst();
   }

   /** Right up to the seat, not just close to it. */
   @Nullable
   private Path pathTo(Vec3 spot) {
      return this.dog.getNavigation().createPath(BlockPos.containing(spot), 0);
   }

   private static boolean canReach(@Nullable Path path) {
      return path != null && path.canReach();
   }

   @Override
   public boolean canContinueToUse() {
      if (this.ownerIsBack()) {
         this.forget();
         this.dog.playSound(SoundEvents.WOLF_PANT, 0.6F, this.dog.getVoicePitch());
         return false;
      }

      return this.canUse();
   }

   @Override
   public void tick() {
      this.dog.getLookControl().setLookAt(this.body.x, this.body.y, this.body.z);
      if (this.seated) {
         if (this.dog.position().distanceToSqr(this.seat) > 9.0) {
            // Something pushed it away
            this.start();
            this.dog.setInSittingPose(false);
         } else if (--this.nextWhine <= 0) {
            this.nextWhine = this.adjustedTickDelay(600 + this.dog.getRandom().nextInt(900));
            this.dog.playSound(SoundEvents.WOLF_WHINE, 0.4F, this.dog.getVoicePitch());
         }

         return;
      }

      this.walked++;
      boolean there = this.dog.position().distanceToSqr(this.seat) < NEXT_TO_IT * NEXT_TO_IT && (this.dog.getNavigation().isDone() || this.dog.position().distanceToSqr(this.seat) < 0.2);
      if (there || this.walked > this.adjustedTickDelay(GIVE_UP_TICKS)) {
         this.dog.getNavigation().stop();
         if (!there) {
            this.seat = this.dog.position();
         }

         if (this.dog.isInWaterOrBubble()) {
            this.forget();
         } else if (this.dog.onGround()) {
            this.seated = true;
            this.dog.setInSittingPose(true);
         }
      } else if (this.walked % this.adjustedTickDelay(20) == 1) {
         Path path = this.pathTo(this.seat);
         if (!canReach(path)) {
            // From here another side may be open
            Vec3 other = this.findSeat();
            if (other != null && !other.equals(this.seat)) {
               this.seat = other;
               path = this.pathTo(other);
            }
         }

         this.dog.getNavigation().moveTo(path, 1.1);
      }
   }

   @Override
   public void stop() {
      this.dog.getNavigation().stop();
      this.dog.setInSittingPose(false);
   }
}
