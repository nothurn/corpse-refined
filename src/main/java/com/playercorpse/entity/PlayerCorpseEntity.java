package com.playercorpse.entity;

import com.mojang.logging.LogUtils;
import com.playercorpse.Burial;
import com.playercorpse.CorpsePlacement;
import com.playercorpse.CorpsePose;
import com.playercorpse.Digging;
import com.playercorpse.Fall;
import com.playercorpse.PlayerCorpseConfig;
import com.playercorpse.PlayerCorpseCorpseTracker;
import com.playercorpse.PlayerCorpseNetworking;
import com.playercorpse.SavedItems;
import com.playercorpse.block.GraveStyle;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.client.LocalHands;
import com.playercorpse.menu.EntityLootContainer;
import com.playercorpse.menu.PlayerCorpseMenu;
import com.playercorpse.registry.PlayerCorpseEntities;
import com.playercorpse.registry.PlayerCorpseMenus;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public class PlayerCorpseEntity extends LivingEntity {
   private static final Logger LOGGER = LogUtils.getLogger();
   public static final int CONTAINER_SIZE = 36;
   private static final EquipmentSlot[] EQUIPMENT_SLOT_ORDER = new EquipmentSlot[]{
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
   };
   public static final int EQUIPMENT_SIZE = EQUIPMENT_SLOT_ORDER.length;
   private static final long GRAVE_RETRY_TICKS = 200L;
   /** Every new progress value is sent to the clients and makes them build a new texture, so it moves in small steps. */
   private static final int PROGRESS_STEPS = 256;
   /** Bit that vanilla leaves unused. A data field of its own would crash clients that still run an older version. */
   private static final int FLAG_EMPTY = 2;
   private static final EntityDataAccessor<String> DATA_OWNER_NAME = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.STRING);
   private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER_UUID = SynchedEntityData.defineId(
      PlayerCorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID
   );
   private static final EntityDataAccessor<Byte> DATA_DECAY_PHASE = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.BYTE);
   private static final EntityDataAccessor<Float> DATA_PHASE_PROGRESS = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Byte> DATA_DEATH_CAUSE = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.BYTE);
   private static final EntityDataAccessor<ItemStack> DATA_HELD_ITEM = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.ITEM_STACK);
   private static final EntityDataAccessor<ItemStack> DATA_EQUIPMENT_HEAD = SynchedEntityData.defineId(
      PlayerCorpseEntity.class, EntityDataSerializers.ITEM_STACK
   );
   private static final EntityDataAccessor<ItemStack> DATA_EQUIPMENT_CHEST = SynchedEntityData.defineId(
      PlayerCorpseEntity.class, EntityDataSerializers.ITEM_STACK
   );
   private static final EntityDataAccessor<ItemStack> DATA_EQUIPMENT_LEGS = SynchedEntityData.defineId(
      PlayerCorpseEntity.class, EntityDataSerializers.ITEM_STACK
   );
   private static final EntityDataAccessor<ItemStack> DATA_EQUIPMENT_FEET = SynchedEntityData.defineId(
      PlayerCorpseEntity.class, EntityDataSerializers.ITEM_STACK
   );
   private static final EntityDataAccessor<ItemStack> DATA_EQUIPMENT_OFFHAND = SynchedEntityData.defineId(
      PlayerCorpseEntity.class, EntityDataSerializers.ITEM_STACK
   );
   private static final EntityDataAccessor<Boolean> DATA_BISECTED = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Float> DATA_BISECT_RIP_X = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Float> DATA_BISECT_RIP_Z = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Integer> DATA_BISECT_SEED = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Boolean> DATA_DIGGABLE = SynchedEntityData.defineId(PlayerCorpseEntity.class, EntityDataSerializers.BOOLEAN);
   private final SimpleContainer inventory = new EntityLootContainer(this, 36);
   private final SimpleContainer equipment = new EntityLootContainer(this, EQUIPMENT_SIZE);
   private DecayPhase phase = DecayPhase.HOLD_FRESH;
   /**
    * 2026-08-12c: changed from long to double to support fractional per-tick increments (see
    * environmentalDecayRate() below) - a corpse decaying at e.g. 0.6x speed in a cold biome needs
    * genuine fractional accumulation, not just a scaled integer duration, since the environment can
    * change mid-phase (a corpse dragged out of water, or into a different biome, doesn't happen in
    * this mod, but the rate itself can still change tick-to-tick as game state changes around a
    * stationary corpse - e.g. a cold snap, or someone filling in the water it was sitting in).
    * COMPATIBILITY NOTE, flagged honestly: NBT persistence below changed from putLong/getLong to
    * putDouble/getDouble under the SAME "PhaseTicks" key. CompoundTag#getDouble returns 0.0 if the
    * stored tag is actually a LongTag (different NBT tag type, same key) - any corpse saved by a
    * pre-2026-08-12c build and loaded by this one will have its phaseTicks silently reset to 0 (back
    * to the start of its current phase, NOT a different phase - DecayPhase itself is a separate,
    * unaffected string field). Not a data-destroying change (no items lost) but a real, visible
    * behavior change for any corpse that already exists in a save from before this update.
    */
   private double phaseTicks;
   private long ageInTicks;
   private long emptyTicks;
   private boolean openedByAnyone;
   private boolean placementValidated;
   /** How the body fell and lies; null only until it is worked out or has arrived. */
   @Nullable
   private Fall bodyPose;
   private int poseAge;
   private int sceneAge;
   private long nextGraveAttempt;
   private final Digging digging = new Digging();
   @Nullable
   private ServerPlayer digger;
   private final int[] generalOriginalSlot = new int[36];
   private double anchorX;
   private double anchorY;
   private double anchorZ;
   private boolean anchorSet;
   /** Loaded somewhere else than where it was saved. */
   private boolean carriedOff;
   private String deathCauseText = "";
   private long deathEpochSec = 0L;
   private static final double HITBOX_HALF_LENGTH = 0.9;
   private static final double HITBOX_HALF_WIDTH = 0.3;
   private static final double HITBOX_HEIGHT = 0.6;

   public static int equipmentContainerIndex(EquipmentSlot slot) {
      for (int i = 0; i < EQUIPMENT_SLOT_ORDER.length; i++) {
         if (EQUIPMENT_SLOT_ORDER[i] == slot) {
            return i;
         }
      }

      return -1;
   }

   /** The player inventory continues after its 36 general slots with feet, legs, chest, head and offhand (36 to 40). */
   public static int equipmentIndexForPlayerInventorySlot(int playerSlot) {
      return switch (playerSlot) {
         case 36 -> equipmentContainerIndex(EquipmentSlot.FEET);
         case 37 -> equipmentContainerIndex(EquipmentSlot.LEGS);
         case 38 -> equipmentContainerIndex(EquipmentSlot.CHEST);
         case 39 -> equipmentContainerIndex(EquipmentSlot.HEAD);
         case 40 -> equipmentContainerIndex(EquipmentSlot.OFFHAND);
         default -> -1;
      };
   }

   public static EquipmentSlot equipmentSlotAt(int index) {
      return EQUIPMENT_SLOT_ORDER[index];
   }

   public static int generalSlotForPlayerInventorySlot(int playerInventoryIndex) {
      if (playerInventoryIndex >= 0 && playerInventoryIndex < 9) {
         return 27 + playerInventoryIndex;
      } else {
         return playerInventoryIndex >= 9 && playerInventoryIndex < 36 ? playerInventoryIndex - 9 : -1;
      }
   }

   public PlayerCorpseEntity(EntityType<? extends PlayerCorpseEntity> type, Level level) {
      super(type, level);
      Arrays.fill(this.generalOriginalSlot, -1);
      this.setNoGravity(true);
      this.noPhysics = true;
      this.blocksBuilding = false;
   }

   public void anchorHere() {
      this.anchorX = this.getX();
      this.anchorY = this.getY();
      this.anchorZ = this.getZ();
      this.anchorSet = true;
   }

   protected AABB makeBoundingBox() {
      if (this.bodyPose != null) {
         return this.bodyPose.box().move(this.position().subtract(this.bodyPose.restingPlace()));
      }

      boolean longAlongX = this.getDirection().getAxis() == Axis.X;
      double halfX = longAlongX ? 0.9 : 0.3;
      double halfZ = longAlongX ? 0.3 : 0.9;
      double x = this.getX();
      double y = this.getY();
      double z = this.getZ();
      return new AABB(x - halfX, y, z - halfZ, x + halfX, y + 0.6, z + halfZ);
   }

   public void setYRot(float yRot) {
      super.setYRot(yRot);
      this.setBoundingBox(this.makeBoundingBox());
   }

   public void knockback(double strength, double x, double z) {
   }

   public boolean isPushedByFluid() {
      return false;
   }

   public boolean isInvulnerableTo(DamageSource damageSource) {
      return true;
   }

   public void setOwner(UUID ownerUuid, String ownerName) {
      this.entityData.set(DATA_OWNER_UUID, Optional.of(ownerUuid));
      this.entityData.set(DATA_OWNER_NAME, ownerName);
      this.setCustomName(Component.literal(ownerName.isEmpty() ? "Corpse" : "Corpse of " + ownerName));
      this.setCustomNameVisible(false);
   }

   public Optional<UUID> getOwnerUuid() {
      return (Optional<UUID>)this.entityData.get(DATA_OWNER_UUID);
   }

   public String getOwnerName() {
      return (String)this.entityData.get(DATA_OWNER_NAME);
   }

   public DecayPhase getDecayPhase() {
      byte ordinal = (Byte)this.entityData.get(DATA_DECAY_PHASE);
      return DecayPhase.values()[ordinal];
   }

   /**
    * Progress (0-1) within the current phase only - resets to 0 on every
    * phase transition, does not represent overall corpse lifetime.
    */
   public float getPhaseProgress() {
      return (Float)this.entityData.get(DATA_PHASE_PROGRESS);
   }

   private void setPhase(DecayPhase newPhase) {
      this.entityData.set(DATA_DECAY_PHASE, (byte)newPhase.ordinal());
      this.phase = newPhase;
      this.phaseTicks = 0.0;
      this.entityData.set(DATA_PHASE_PROGRESS, 0.0F);
   }

   public boolean hasBeenOpened() {
      return this.openedByAnyone;
   }

   public void setHeldItemForRender(ItemStack stack) {
      this.entityData.set(DATA_HELD_ITEM, stack);
   }

   public ItemStack getHeldItemForRender() {
      return (ItemStack)this.entityData.get(DATA_HELD_ITEM);
   }

   public void setDeathCauseCategory(DeathCauseCategory category) {
      this.entityData.set(DATA_DEATH_CAUSE, (byte)category.ordinal());
   }

   public DeathCauseCategory getDeathCauseCategory() {
      return DeathCauseCategory.values()[this.entityData.get(DATA_DEATH_CAUSE)];
   }

   public void setDeathDetails(String causeText, long epochSec) {
      this.deathCauseText = causeText != null ? causeText.trim() : "";
      this.deathEpochSec = Math.max(0L, epochSec);
   }

   public String getDeathCauseText() {
      return this.deathCauseText;
   }

   public long getDeathEpochSec() {
      return this.deathEpochSec;
   }

   public long getRemainingOwnerLockSeconds(ServerPlayer player) {
      long lockSec = PlayerCorpseConfig.OWNER_ONLY_LOOT_SECONDS.get();
      if (lockSec <= 0L) {
         return 0L;
      }
      Optional<UUID> owner = this.getOwnerUuid();
      if (owner.isEmpty() || owner.get().equals(player.getUUID()) || player.hasPermissions(2)) {
         return 0L;
      }
      long elapsedSec = this.ageInTicks / 20L;
      return Math.max(0L, lockSec - elapsedSec);
   }

   public static String formatDeathSummary(String ownerName, String causeText, long deathEpochSec) {
      StringBuilder sb = new StringBuilder();
      if (ownerName != null && !ownerName.isBlank()) {
         sb.append(ownerName);
      }
      if (causeText != null && !causeText.isBlank()) {
         if (!sb.isEmpty()) {
            sb.append(" · ");
         }
         sb.append(causeText);
      }
      if (deathEpochSec > 0L) {
         long ageSec = Math.max(0L, (System.currentTimeMillis() / 1000L) - deathEpochSec);
         String ago = ageSec < 60L ? ageSec + "s ago" : (ageSec / 60L) + "m ago";
         if (!sb.isEmpty()) {
            sb.append(" (").append(ago).append(')');
         }
      }
      return sb.toString();
   }

   public void setBisected(boolean bisected, float ripX, float ripZ, int seed) {
      float len = Mth.sqrt(ripX * ripX + ripZ * ripZ);
      float nx = len > 1.0E-4F ? ripX / len : 1.0F;
      float nz = len > 1.0E-4F ? ripZ / len : 0.0F;
      this.entityData.set(DATA_BISECTED, bisected);
      this.entityData.set(DATA_BISECT_RIP_X, nx);
      this.entityData.set(DATA_BISECT_RIP_Z, nz);
      this.entityData.set(DATA_BISECT_SEED, seed);
   }

   public boolean isBisected() {
      return (Boolean)this.entityData.get(DATA_BISECTED);
   }

   public float getBisectRipX() {
      return (Float)this.entityData.get(DATA_BISECT_RIP_X);
   }

   public float getBisectRipZ() {
      return (Float)this.entityData.get(DATA_BISECT_RIP_Z);
   }

   public int getBisectSeed() {
      return (Integer)this.entityData.get(DATA_BISECT_SEED);
   }

   public SimpleContainer getInventory() {
      return this.inventory;
   }

   public SimpleContainer getEquipment() {
      return this.equipment;
   }

   public void setGeneralOriginalSlot(int corpseSlot, int originalPlayerSlot) {
      this.generalOriginalSlot[corpseSlot] = originalPlayerSlot;
   }

   public int[] getGeneralOriginalSlots() {
      return this.generalOriginalSlot;
   }

   public boolean isInventoryEmpty() {
      return this.inventory.isEmpty() && this.equipment.isEmpty();
   }

   public void setBodyPose(Fall pose, int age) {
      this.bodyPose = pose;
      this.poseAge = age;
      if (this.level().isClientSide()) {
         // Tells The Crooked Crawler that this corpse draws the torn halves itself, from the first moment on
         this.getPersistentData().putInt("playercorpse_falls", pose.torn() ? pose.seed : -1);
         pose.tick(this.level(), age);
         return;
      }

      Vec3 place = pose.restingPlace();
      this.setYRot(pose.restingYaw());
      this.setYBodyRot(this.getYRot());
      this.setYHeadRot(this.getYRot());
      this.setPos(place.x, Math.max(place.y, this.level().getMinBuildHeight()), place.z);
      this.anchorHere();
      this.placementValidated = true;
   }

   @Nullable
   public Fall getBodyPose() {
      return this.bodyPose;
   }

   /** How much of the blood and the bones on the ground can be seen, 0 to 1. */
   public float sceneShown(float partialTick) {
      return Mth.clamp((this.sceneAge + partialTick - 8.0F) / 50.0F, 0.0F, 1.0F);
   }

   public int getPoseAge() {
      return this.poseAge;
   }

   @Override
   public void startSeenByPlayer(ServerPlayer player) {
      super.startSeenByPlayer(player);
      if (this.bodyPose != null) {
         PlayerCorpseNetworking.sendPose(player, this.getId(), this.poseAge, this.bodyPose);
      }
   }

   /** The halves of a torn body and a body still falling reach beyond the box one clicks on. */
   @Override
   public AABB getBoundingBoxForCulling() {
      return this.getBoundingBox().inflate(this.isBisected() ? 5.0 : 2.5);
   }

   private void tickPose() {
      this.poseAge++;
      if (this.level().isClientSide()) {
         if (this.bodyPose == null && this.tickCount > 20) {
            // The server runs an older version and sends nothing
            this.bodyPose = this.oldPose();
         }

         if (this.bodyPose != null) {
            this.bodyPose.tick(this.level(), this.poseAge);
            if (this.bodyPose.torn()) {
               this.bodyPose.tickPieces(this.level(), this.poseAge);
               // Fades in once the scene of The Crooked Crawler is over, and at once if there never was one
               this.sceneAge = this.getPersistentData().contains("crookedcrawler_scene") ? 0 : this.poseAge > 400 && this.sceneAge == 0 && this.tickCount < 40 ? 60 : this.sceneAge + 1;
            }
         }
      }
   }

   private Fall oldPose() {
      this.poseAge = 1_000_000;
      return CorpsePose.lying(this.level(), this.position(), this.getYRot(), this.isBisected(), this.getBisectRipX(), this.getBisectRipZ(), this.getBisectSeed());
   }

   /** How deep the body has sunk into its grave, 0 to 1. */
   public float buriedDepth(float partialTick) {
      return this.digging.depth(partialTick);
   }

   @Override
   public void handleEntityEvent(byte id) {
      if (id == Burial.DIG_EVENT) {
         this.digging.click();
      } else {
         super.handleEntityEvent(id);
      }
   }

   private void tickBurial(ServerLevel level) {
      ServerPlayer player = this.digger;
      if (player == null) {
         return;
      }

      if (player.isRemoved() || !player.isAlive() || player.level() != level) {
         this.digger = null;
      } else if (this.digging.isFinished()) {
         this.digger = null;
         this.digging.reset();
         GraveMarkerBlockEntity grave = Burial.mayFinish(player, this) ? this.placeGrave(level, GraveStyle.STONE, player) : null;
         if (grave != null) {
            this.discard();
            Burial.finish(level, grave, player);
         }
      } else if (this.digging.wasSingleClick()) {
         this.digger = null;
         if (!this.isInventoryEmpty() && player.canInteractWithEntity(this, 1.0)) {
            this.open(player);
         }
      }
   }

   public void tick() {
      super.tick();
      this.tickPose();
      this.digging.tick();
      if (this.level() instanceof ServerLevel serverLevel) {
         this.tickBurial(serverLevel);
         if (this.isRemoved()) {
            return;
         }
      }

      if (!this.placementValidated && this.level() instanceof ServerLevel serverLevel) {
         this.placementValidated = true;
         Vec3 previousPosition = this.position();
         if (!CorpsePlacement.isSafe(serverLevel, this)) {
            Optional<Vec3> safePosition = CorpsePlacement.findSafePosition(serverLevel, this, previousPosition);
            if (safePosition.isPresent()) {
               Vec3 relocatedPosition = safePosition.get();
               this.setPos(relocatedPosition.x, relocatedPosition.y, relocatedPosition.z);
               LOGGER.warn(
                  "[PlayerCorpse] Relocated loaded corpse {} from unsafe position {} to {}",
                  this.getId(), previousPosition, relocatedPosition
               );
            } else {
               LOGGER.error("[PlayerCorpse] Could not relocate corpse {} from unsafe position {}", this.getId(), previousPosition);
            }
         }

         // anchorSet was historically not persisted. Re-anchor after the
         // one-time validation so old saved corpses remain fixed too.
         this.anchorHere();
         // Saved before bodies could fall: it gets its own way of lying now and keeps it
         Fall pose = this.oldPose();
         this.setBodyPose(pose, this.poseAge);
         for (ServerPlayer player : serverLevel.players()) {
            if (serverLevel.getChunkSource().chunkMap.getPlayers(this.chunkPosition(), false).contains(player)) {
               PlayerCorpseNetworking.sendPose(player, this.getId(), this.poseAge, pose);
            }
         }
      }

      if (!this.getDeltaMovement().equals(Vec3.ZERO)) {
         this.setDeltaMovement(Vec3.ZERO);
      }

      if (this.anchorSet) {
         int minY = this.level().getMinBuildHeight();
         if (this.anchorY < minY) {
            this.anchorY = minY;
         }

         // 2026-08-17, epsilon instead of exact equality (flagged by a pasted-in code review,
         // verified against this exact code before applying): setDeltaMovement(ZERO) a few lines up
         // stops the corpse from accelerating, but vanilla physics (gravity integration, block
         // collision resolution) still nudges getX/Y/Z by sub-ulp floating-point amounts most
         // ticks even at rest. The old exact != comparison caught that drift and called
         // super.setPos() essentially every tick, each call rebuilding the bounding box and
         // touching the chunk's entity slice for no visible effect - the corpse never actually
         // looks like it moved either way. 1.0E-4 blocks (~0.1mm) is far below anything visible or
         // physically meaningful here, so this only suppresses no-op churn, not real correction.
         if (this.distanceToSqr(this.anchorX, this.anchorY, this.anchorZ) > 1.0E-4) {
            super.setPos(this.anchorX, this.anchorY, this.anchorZ);
         }
      }

      if (!this.level().isClientSide()) {
         this.syncEquipmentDisplay();
         this.syncHeldItemDisplay();
         this.setSharedFlag(FLAG_EMPTY, this.isInventoryEmpty());
         this.entityData.set(DATA_DIGGABLE, Burial.isOn());
         this.ageInTicks++;
         if (this.isInventoryEmpty()) {
            this.emptyTicks++;
            if (this.emptyTicks >= (Long)PlayerCorpseConfig.EMPTY_DECAY_TICKS.get() && this.phase == DecayPhase.HOLD_FRESH) {
               // Empty corpses may begin decaying sooner, but must still traverse BUILD,
               // HOLD_FULL_SHROUD and EROSION. Jumping directly to the skeleton phase made
               // the player model change into a skeleton in one frame.
               this.setPhase(DecayPhase.BUILD);
            }
         } else {
            this.emptyTicks = 0L;
         }

         this.tickDecayPhase();
         if ((Boolean)PlayerCorpseConfig.FORCE_DESPAWN_ENABLED.get() && this.ageInTicks >= (Long)PlayerCorpseConfig.FORCE_DESPAWN_TICKS.get()) {
            this.discard();
         }
      }
   }

   private static long durationTicksFor(DecayPhase decayPhase) {
      return switch (decayPhase) {
         case HOLD_FRESH -> (Long)PlayerCorpseConfig.HOLD_FRESH_TICKS.get();
         case BUILD -> (Long)PlayerCorpseConfig.DECAY_TICKS.get();
         case HOLD_FULL_SHROUD -> (Long)PlayerCorpseConfig.HOLD_FULL_SHROUD_TICKS.get();
         case EROSION -> (Long)PlayerCorpseConfig.SHROUD_EROSION_TICKS.get();
         case HOLD_FULL_SKELETON -> (Long)PlayerCorpseConfig.HOLD_FULL_SKELETON_TICKS.get();
         case ASH -> (Long)PlayerCorpseConfig.ASH_TICKS.get();
      };
   }

   private static float steppedProgress(double progress) {
      return (float)Mth.floor(Mth.clamp(progress, 0.0, 1.0) * PROGRESS_STEPS) / PROGRESS_STEPS;
   }

   private void tickDecayPhase() {
      this.phaseTicks += this.environmentalDecayRate();
      long duration = durationTicksFor(this.phase);
      float progress = steppedProgress(this.phaseTicks / (double)duration);
      if (progress != this.getPhaseProgress()) {
         this.entityData.set(DATA_PHASE_PROGRESS, progress);
      }

      if (this.phaseTicks >= duration) {
         if (this.phase.isFinal()) {
            this.completeAshAndDiscard();
         } else {
            this.setPhase(this.phase.next());
         }
      }
   }

   /**
    * 2026-08-12c, new feature (not part of the original RECOVERY.md spec, added at Noah's explicit
    * request): how many "phase ticks" this real tick is worth, before duration comparison. 1.0 = the
    * old, unconditional behavior (one real tick = one phase tick). Water speeds decay up
    * (bacterial/erosive action in water is the real-world intuition, not a cited source - a game-
    * design choice); cold biomes slow it down (the same "cold preserves" intuition every game with a
    * decay mechanic leans on). Both apply independently and combine multiplicatively if both are
    * true at once (e.g. icy water) - see PlayerCorpseConfig.WATER_DECAY_SPEED_MULTIPLIER's own doc
    * for why that's a judgment call, not a verified spec.
    *
    * isInWater() is a long-standing, stable Entity method - low risk. The cold check
    * (Biome#getTemperature(BlockPos) < 0.15, the same threshold vanilla uses for snow-vs-rain)
    * could NOT be verified against the real decompiled 1.21.1 source in this environment (no
    * Minecraft assets/javap access here at all, unlike every API this project has used up to this
    * point, which was always checked against the real client jar before use) - flagged explicitly,
    * please confirm this actually compiles before trusting it, same discipline this project has
    * always applied, just without the tool access to do it myself this time.
    */
   private double environmentalDecayRate() {
      double rate = 1.0;
      if (this.isInWater()) {
         rate *= (Double)PlayerCorpseConfig.WATER_DECAY_SPEED_MULTIPLIER.get();
      }

      if (this.level() instanceof ServerLevel serverLevel) {
         Biome biome = serverLevel.getBiome(this.blockPosition()).value();
         if (biome.coldEnoughToSnow(this.blockPosition())) {
            rate *= (Double)PlayerCorpseConfig.COLD_DECAY_SPEED_MULTIPLIER.get();
         }
      }

      return rate;
   }

   /**
    * Ash phase complete: spawn a grave marker transferring both containers
    * if anything remains (RECOVERY.md section 7 - "nur wenn noch Loot drin
    * ist"), then discard. If the corpse is already empty, nothing is
    * spawned and discard() below simply removes it - remove()'s own
    * ground-drop fallback is a no-op too, since there's nothing left in
    * either container.
    *
    * 2026-08-12c: RECOVERY.md's original "only if loot remains" rule is now overridable via
    * PlayerCorpseConfig.ALWAYS_SPAWN_GRAVE_MARKER (default false, so the original behavior above is
    * completely unchanged unless a server operator opts in) - when enabled, a marker spawns
    * regardless, as a pure memorial. transferFrom() below is unaffected either way: called with
    * empty containers, it just transfers nothing, same method, no special-casing needed.
   */
   private void completeAshAndDiscard() {
      if (this.ageInTicks < this.nextGraveAttempt) {
         return;
      }

      boolean shouldSpawnMarker = (Boolean)PlayerCorpseConfig.GRAVE_MARKERS_ENABLED.get()
         && (!this.isInventoryEmpty() || (Boolean)PlayerCorpseConfig.ALWAYS_SPAWN_GRAVE_MARKER.get());
      if (shouldSpawnMarker && this.level() instanceof ServerLevel serverLevel && this.placeGrave(serverLevel, GraveStyle.CROSS, null) == null && !this.isInventoryEmpty()) {
         // No room for a grave anywhere near. Keep the corpse with everything in it and look again later.
         if (this.nextGraveAttempt == 0L) {
            LOGGER.warn("[PlayerCorpse] No room for a grave near {}; the corpse stays there until there is", this.blockPosition());
         }

         this.nextGraveAttempt = this.ageInTicks + GRAVE_RETRY_TICKS;
         return;
      }

      this.discard();
   }

   @Nullable
   private GraveMarkerBlockEntity placeGrave(ServerLevel level, GraveStyle style, @Nullable ServerPlayer digger) {
      GraveMarkerBlockEntity grave = Burial.makeGrave(level, this.blockPosition(), this.getOwnerUuid().orElse(null), style, digger);
      if (grave != null) {
         grave.transferFrom(this.inventory, this.equipment, this.generalOriginalSlot);
         grave.copyOwnerAndDeathMetadata(this.getOwnerUuid().orElse(null), this.getOwnerName(), this.deathCauseText, this.deathEpochSec);
         if (style.hasInscription()) {
            grave.dug(digger, Component.empty(), Component.literal(this.getOwnerName()));
         }
      }

      return grave;
   }

   @Override
   public void onAddedToLevel() {
      super.onAddedToLevel();
      if (this.carriedOff && this.level() instanceof ServerLevel serverLevel) {
         this.carriedOff = false;
         PlayerCorpseCorpseTracker.carriedOff(serverLevel, this);
      }
   }

   public void remove(RemovalReason reason) {
      if (reason.shouldDestroy() && this.level() instanceof ServerLevel serverLevel) {
         PlayerCorpseCorpseTracker.stopTracking(serverLevel, this);
      }

      if (reason.shouldDestroy() && !this.level().isClientSide() && !this.isInventoryEmpty()) {
         this.dropContainer(this.inventory);
         this.dropContainer(this.equipment);
      }

      super.remove(reason);
   }

   private void dropContainer(SimpleContainer container) {
      for (int i = 0; i < container.getContainerSize(); i++) {
         ItemStack stack = container.getItem(i);
         if (!stack.isEmpty()) {
            this.level().addFreshEntity(new ItemEntity(this.level(), this.getX(), this.getY(), this.getZ(), stack));
         }
      }

      container.clearContent();
   }

   public InteractionResult interact(Player player, InteractionHand hand) {
      if (hand != InteractionHand.MAIN_HAND) {
         return InteractionResult.PASS;
      }

      if (!this.level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
         long lockedSec = this.getRemainingOwnerLockSeconds(serverPlayer);
         if (lockedSec > 0L) {
            serverPlayer.displayClientMessage(
               Component.literal("Corpse is protected for its owner (" + lockedSec + "s left).").withStyle(ChatFormatting.RED),
               true
            );
            return InteractionResult.sidedSuccess(false);
         }

         if (Burial.wantsToDig(player, player.getItemInHand(hand)) && this.level() instanceof ServerLevel serverLevel) {
            this.digger = serverPlayer;
            this.digging.click();
            Burial.digOnce(serverLevel, this);
            return InteractionResult.sidedSuccess(false);
         }

         this.open(serverPlayer);
      }

      return InteractionResult.sidedSuccess(this.level().isClientSide());
   }

   private void open(ServerPlayer serverPlayer) {
      if (!this.openedByAnyone) {
         this.openedByAnyone = true;
      }

      if (this.level() instanceof ServerLevel serverLevel) {
         PlayerCorpseCorpseTracker.stopTracking(serverLevel, this);
      }

      if (serverPlayer.isShiftKeyDown() && PlayerCorpseConfig.QUICK_RESTORE_ON_SNEAK.get()) {
         int restored = PlayerCorpseNetworking.quickRestoreAll(serverPlayer, this.equipment, this.inventory, this.generalOriginalSlot);
         int remaining = PlayerCorpseNetworking.countNonEmptyStacks(this.equipment)
            + PlayerCorpseNetworking.countNonEmptyStacks(this.inventory);
         if (restored > 0) {
            this.level().playSound(null, this.getX(), this.getY() + 0.4, this.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.75F, 1.0F);
            String summary = remaining == 0
               ? "Restored " + restored + " stack(s) into original slots."
               : "Restored " + restored + " stack(s) (" + remaining + " left in corpse).";
            serverPlayer.displayClientMessage(Component.literal(summary).withStyle(ChatFormatting.GREEN), true);
         } else if (remaining == 0) {
            serverPlayer.displayClientMessage(Component.literal("Corpse is empty.").withStyle(ChatFormatting.GRAY), true);
         } else {
            serverPlayer.displayClientMessage(Component.literal("Inventory full (" + remaining + " stack(s) left in corpse).").withStyle(ChatFormatting.YELLOW), true);
         }
         return;
      }

      String deathInfo = formatDeathSummary(this.getOwnerName(), this.deathCauseText, this.deathEpochSec);
      if (!deathInfo.isEmpty()) {
         serverPlayer.displayClientMessage(Component.literal(deathInfo).withStyle(ChatFormatting.GRAY), true);
      }

      Component title = (Component)(this.getCustomName() != null ? this.getCustomName() : Component.literal("Corpse"));
      serverPlayer.openMenu(
         new SimpleMenuProvider(
            (containerId, playerInventory, p) -> new PlayerCorpseMenu(
               (MenuType<?>)PlayerCorpseMenus.CORPSE_MENU.get(), containerId, playerInventory, this.equipment, this.inventory, this.generalOriginalSlot
            ),
            title
         )
      );
   }

   /** With nothing left to take, clicks go through to whatever is behind the corpse, unless someone wants to bury it. */
   public boolean isPickable() {
      return !this.getSharedFlag(FLAG_EMPTY) || this.level().isClientSide() && this.entityData.get(DATA_DIGGABLE) && LocalHands.wantToDig();
   }

   public boolean isPushable() {
      return false;
   }

   protected void doPush(Entity entity) {
   }

   public Iterable<ItemStack> getArmorSlots() {
      return List.of(
         this.getItemBySlot(EquipmentSlot.FEET),
         this.getItemBySlot(EquipmentSlot.LEGS),
         this.getItemBySlot(EquipmentSlot.CHEST),
         this.getItemBySlot(EquipmentSlot.HEAD)
      );
   }

   public ItemStack getItemBySlot(EquipmentSlot slot) {
      if (slot == EquipmentSlot.MAINHAND) {
         return this.getHeldItemForRender();
      }

      EntityDataAccessor<ItemStack> accessor = syncedEquipmentAccessor(slot);
      return accessor != null ? (ItemStack)this.entityData.get(accessor) : ItemStack.EMPTY;
   }

   @Nullable
   private static EntityDataAccessor<ItemStack> syncedEquipmentAccessor(EquipmentSlot slot) {
      return switch (slot) {
         case HEAD -> DATA_EQUIPMENT_HEAD;
         case CHEST -> DATA_EQUIPMENT_CHEST;
         case LEGS -> DATA_EQUIPMENT_LEGS;
         case FEET -> DATA_EQUIPMENT_FEET;
         case OFFHAND -> DATA_EQUIPMENT_OFFHAND;
         default -> null;
      };
   }

   /** Also called before the corpse enters the world: otherwise it lies there without its armor for the first moments. */
   public void syncEquipmentDisplay() {
      for (int i = 0; i < EQUIPMENT_SIZE; i++) {
         EntityDataAccessor<ItemStack> accessor = syncedEquipmentAccessor(EQUIPMENT_SLOT_ORDER[i]);
         ItemStack current = this.equipment.getItem(i);
         if (!ItemStack.matches(current, (ItemStack)this.entityData.get(accessor))) {
            this.entityData.set(accessor, current.copy());
         }
      }
   }

   /**
    * The held item is captured separately at death so the renderer can keep
    * the exact death pose. It must not outlive the corresponding loot stack:
    * container mutations happen through the menu/network handlers and do not
    * call setItemSlot on this synthetic LivingEntity.
    */
   private void syncHeldItemDisplay() {
      ItemStack displayed = this.getHeldItemForRender();
      if (!displayed.isEmpty() && !this.containsItemType(displayed)) {
         this.entityData.set(DATA_HELD_ITEM, ItemStack.EMPTY);
      }
   }

   private boolean containsItemType(ItemStack displayed) {
      for (int i = 0; i < this.inventory.getContainerSize(); i++) {
         ItemStack stack = this.inventory.getItem(i);
         if (!stack.isEmpty() && stack.getItem() == displayed.getItem()) {
            return true;
         }
      }

      for (int i = 0; i < this.equipment.getContainerSize(); i++) {
         ItemStack stack = this.equipment.getItem(i);
         if (!stack.isEmpty() && stack.getItem() == displayed.getItem()) {
            return true;
         }
      }

      return false;
   }

   public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
   }

   public HumanoidArm getMainArm() {
      return HumanoidArm.RIGHT;
   }

   protected void defineSynchedData(Builder builder) {
      super.defineSynchedData(builder);
      builder.define(DATA_OWNER_NAME, "");
      builder.define(DATA_OWNER_UUID, Optional.empty());
      builder.define(DATA_DECAY_PHASE, (byte)DecayPhase.HOLD_FRESH.ordinal());
      builder.define(DATA_PHASE_PROGRESS, 0.0F);
      builder.define(DATA_DEATH_CAUSE, (byte)DeathCauseCategory.OTHER.ordinal());
      builder.define(DATA_HELD_ITEM, ItemStack.EMPTY);
      builder.define(DATA_EQUIPMENT_HEAD, ItemStack.EMPTY);
      builder.define(DATA_EQUIPMENT_CHEST, ItemStack.EMPTY);
      builder.define(DATA_EQUIPMENT_LEGS, ItemStack.EMPTY);
      builder.define(DATA_EQUIPMENT_FEET, ItemStack.EMPTY);
      builder.define(DATA_EQUIPMENT_OFFHAND, ItemStack.EMPTY);
      builder.define(DATA_BISECTED, false);
      builder.define(DATA_BISECT_RIP_X, 1.0F);
      builder.define(DATA_BISECT_RIP_Z, 0.0F);
      builder.define(DATA_BISECT_SEED, 0);
      builder.define(DATA_DIGGABLE, false);
   }

   public void addAdditionalSaveData(CompoundTag compound) {
      SavedItems.save(compound, this.inventory, this.generalOriginalSlot, this.equipment, this.registryAccess());
      compound.putString("OwnerName", this.getOwnerName());
      this.getOwnerUuid().ifPresent(uuid -> compound.putUUID("OwnerUUID", uuid));
      compound.putString("DecayPhase", this.phase.name());
      // 2026-08-12c: putLong -> putDouble (phaseTicks is now fractional - see that field's own
      // doc for the load-compatibility consequence for pre-existing saved corpses).
      compound.putDouble("PhaseTicks", this.phaseTicks);
      compound.putBoolean("OpenedByAnyone", this.openedByAnyone);
      compound.putLong("AgeInTicks", this.ageInTicks);
      compound.putLong("EmptyTicks", this.emptyTicks);
      compound.putByte("DeathCause", (byte)this.getDeathCauseCategory().ordinal());
      if (!this.getHeldItemForRender().isEmpty()) {
         compound.put("HeldItemForRender", this.getHeldItemForRender().save(this.registryAccess()));
      }
      if (this.bodyPose != null) {
         compound.put("BodyPose", this.bodyPose.save());
         compound.putInt("BodyPoseAge", this.poseAge);
      }
      if (this.isBisected()) {
         compound.putBoolean("Bisected", true);
         compound.putFloat("BisectRipX", this.getBisectRipX());
         compound.putFloat("BisectRipZ", this.getBisectRipZ());
         compound.putInt("BisectSeed", this.getBisectSeed());
      }
      if (!this.deathCauseText.isEmpty()) {
         compound.putString("DeathCauseText", this.deathCauseText);
      }
      if (this.deathEpochSec > 0L) {
         compound.putLong("DeathEpochSec", this.deathEpochSec);
      }
   }

   public void readAdditionalSaveData(CompoundTag compound) {
      SavedItems.load(compound, this.inventory, this.generalOriginalSlot, this.equipment, this.registryAccess());

      this.entityData.set(DATA_OWNER_NAME, compound.getString("OwnerName"));
      if (compound.hasUUID("OwnerUUID")) {
         this.entityData.set(DATA_OWNER_UUID, Optional.of(compound.getUUID("OwnerUUID")));
      }

      DecayPhase savedPhase = DecayPhase.HOLD_FRESH;
      if (compound.contains("DecayPhase")) {
         try {
            savedPhase = DecayPhase.valueOf(compound.getString("DecayPhase"));
         } catch (IllegalArgumentException e) {
            savedPhase = DecayPhase.HOLD_FRESH;
         }
      }

      this.phase = savedPhase;
      this.entityData.set(DATA_DECAY_PHASE, (byte)savedPhase.ordinal());
      // 2026-08-12c: getLong -> getDouble (see phaseTicks' own doc - resets to 0 for corpses saved
      // by a pre-2026-08-12c build, since CompoundTag#getDouble returns 0.0 against a stored LongTag).
      this.phaseTicks = compound.getDouble("PhaseTicks");
      long durationForSavedPhase = durationTicksFor(savedPhase);
      this.entityData.set(DATA_PHASE_PROGRESS, steppedProgress(this.phaseTicks / (double)durationForSavedPhase));
      this.openedByAnyone = compound.getBoolean("OpenedByAnyone");
      this.ageInTicks = compound.getLong("AgeInTicks");
      this.emptyTicks = compound.getLong("EmptyTicks");
      int deathCauseOrdinal = compound.getByte("DeathCause") & 255;
      if (deathCauseOrdinal < DeathCauseCategory.values().length) {
         this.entityData.set(DATA_DEATH_CAUSE, (byte)deathCauseOrdinal);
      }

      if (compound.contains("HeldItemForRender")) {
         this.entityData.set(DATA_HELD_ITEM, ItemStack.parseOptional(this.registryAccess(), compound.getCompound("HeldItemForRender")));
      }
      if (compound.getBoolean("Bisected")) {
         this.setBisected(
            true,
            compound.contains("BisectRipX") ? compound.getFloat("BisectRipX") : 1.0F,
            compound.contains("BisectRipZ") ? compound.getFloat("BisectRipZ") : 0.0F,
            compound.getInt("BisectSeed")
         );
      }
      this.deathCauseText = compound.getString("DeathCauseText");
      this.deathEpochSec = compound.getLong("DeathEpochSec");
      if (compound.contains("BodyPose")) {
         this.bodyPose = Fall.load(compound.getCompound("BodyPose"));
         this.poseAge = compound.getInt("BodyPoseAge");
         if (this.bodyPose != null) {
            Vec3 place = this.bodyPose.restingPlace();
            if (new Vec3(place.x, Math.max(place.y, this.level().getMinBuildHeight()), place.z).distanceToSqr(this.position()) < 1.0) {
               this.placementValidated = true;
               this.anchorHere();
            } else {
               // Something carried it off, such as The Crooked Crawler into its burrow. It lies down anew where it is now
               this.bodyPose = null;
               this.carriedOff = true;
            }
         }
      }
   }
}
