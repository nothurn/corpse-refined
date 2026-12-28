package com.playercorpse.entity;

import com.playercorpse.Burial;
import com.playercorpse.CorpsePlacement;
import com.playercorpse.Digging;
import com.playercorpse.PetCorpses;
import com.playercorpse.PetLook;
import com.playercorpse.PlayerCorpseConfig;
import com.playercorpse.PlayerCorpseNetworking;
import com.playercorpse.SavedItems;
import com.playercorpse.block.GraveStyle;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.client.LocalHands;
import com.playercorpse.menu.EntityLootContainer;
import com.playercorpse.menu.PlayerCorpseMenu;
import com.playercorpse.registry.PlayerCorpseMenus;
import java.util.Arrays;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A tamed animal that died. It lies there as it was, with its own coat, collar, saddle and armor, does not decay, and gets
 * its grave from a shovel or by itself after a day.
 */
public class PetCorpseEntity extends Entity {
   private static final EntityDataAccessor<CompoundTag> DATA_LOOK = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.COMPOUND_TAG);
   private static final EntityDataAccessor<Float> DATA_LENGTH = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Float> DATA_THICKNESS = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Long> DATA_DIED = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.LONG);
   /** Where it stood, seen from where it lies. It tips over from there. */
   private static final EntityDataAccessor<Vector3f> DATA_STOOD = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.VECTOR3);
   private static final EntityDataAccessor<Boolean> DATA_EMPTY = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> DATA_DIGGABLE = SynchedEntityData.defineId(PetCorpseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final int GRAVE_RETRY_TICKS = 200;
   private final SimpleContainer belongings = new EntityLootContainer(this, PlayerCorpseEntity.CONTAINER_SIZE);
   private final SimpleContainer nothingWorn = new EntityLootContainer(this, PlayerCorpseEntity.EQUIPMENT_SIZE);
   private final int[] noOrigins = new int[PlayerCorpseEntity.CONTAINER_SIZE];
   private final Digging digging = new Digging();
   @Nullable
   private ServerPlayer digger;
   /** The saved animal. Only the server has it, clients get what they need to draw it. */
   private CompoundTag pet = new CompoundTag();
   @Nullable
   private UUID ownerUuid;
   private Component petName = Component.empty();
   private Component together = Component.empty();
   private String deathCauseText = "";
   private long deathEpochSec;
   private long nextGraveAttempt;
   /** Where it last lay on firm ground, or else where it died. */
   @Nullable
   private Vec3 lastGround;

   public PetCorpseEntity(EntityType<? extends PetCorpseEntity> type, Level level) {
      super(type, level);
      Arrays.fill(this.noOrigins, -1);
      this.blocksBuilding = false;
   }

   public void setPet(CompoundTag pet, float length, float thickness, Vec3 stood, UUID ownerUuid, Component name, Component together, String cause) {
      this.setPet(pet);
      this.entityData.set(DATA_LENGTH, length);
      this.entityData.set(DATA_THICKNESS, thickness);
      this.entityData.set(DATA_DIED, this.level().getGameTime());
      this.entityData.set(DATA_STOOD, stood.toVector3f());
      this.ownerUuid = ownerUuid;
      this.petName = name;
      this.together = together;
      this.deathCauseText = cause;
      this.deathEpochSec = System.currentTimeMillis() / 1000L;
   }

   public void setStoodAt(Vec3 stood) {
      this.entityData.set(DATA_STOOD, stood.toVector3f());
   }

   private void setPet(CompoundTag pet) {
      this.pet = pet;
      if (this.level() instanceof ServerLevel level) {
         this.entityData.set(DATA_LOOK, PetLook.of(level, pet));
      }
   }

   public CompoundTag getPet() {
      return this.pet;
   }

   public CompoundTag getLook() {
      return this.entityData.get(DATA_LOOK);
   }

   public Vector3f getStoodAt() {
      return this.entityData.get(DATA_STOOD);
   }

   public float getAge(float partialTick) {
      return Math.max(0L, this.level().getGameTime() - this.entityData.get(DATA_DIED)) + partialTick;
   }

   public float buriedDepth(float partialTick) {
      return this.digging.depth(partialTick);
   }

   public SimpleContainer getBelongings() {
      return this.belongings;
   }

   /** Puts a copy in, but only all of it or nothing. */
   public boolean layIn(ItemStack stack) {
      SimpleContainer trial = new SimpleContainer(this.belongings.getItems().stream().map(ItemStack::copy).toArray(ItemStack[]::new));
      if (!trial.addItem(stack.copy()).isEmpty()) {
         return false;
      }

      this.belongings.addItem(stack.copy());
      return true;
   }

   @Nullable
   public UUID getOwnerUuid() {
      return this.ownerUuid;
   }

   public Component getPetName() {
      return this.petName;
   }

   @Override
   public EntityDimensions getDimensions(Pose pose) {
      return EntityDimensions.scalable(this.entityData.get(DATA_LENGTH), this.entityData.get(DATA_THICKNESS));
   }

   @Override
   public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
      super.onSyncedDataUpdated(key);
      if (DATA_LENGTH.equals(key) || DATA_THICKNESS.equals(key)) {
         this.refreshDimensions();
      }
   }

   @Override
   protected void defineSynchedData(SynchedEntityData.Builder builder) {
      builder.define(DATA_LOOK, new CompoundTag());
      builder.define(DATA_LENGTH, 0.8F);
      builder.define(DATA_THICKNESS, 0.4F);
      builder.define(DATA_DIED, 0L);
      builder.define(DATA_STOOD, new Vector3f());
      builder.define(DATA_EMPTY, true);
      builder.define(DATA_DIGGABLE, false);
   }

   @Override
   public void tick() {
      super.tick();
      this.digging.tick();
      this.fall();
      if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
         this.entityData.set(DATA_EMPTY, this.belongings.isEmpty());
         this.entityData.set(DATA_DIGGABLE, Burial.isOn());
         if (this.onGround() || this.lastGround == null) {
            this.lastGround = this.position();
         }

         if (this.tickCount % 10 == 0) {
            this.takeOffWhatIsGone();
         }

         this.tickBurial(level);
         if (!this.isRemoved() && this.getAge(0.0F) >= PlayerCorpseConfig.PET_GRAVE_TICKS.get() && level.getGameTime() >= this.nextGraveAttempt) {
            this.nextGraveAttempt = level.getGameTime() + GRAVE_RETRY_TICKS;
            if (PlayerCorpseConfig.GRAVE_MARKERS_ENABLED.get()) {
               if (this.placeGrave(level, null) != null) {
                  this.discard();
               }
            } else if (this.belongings.isEmpty()) {
               this.discard();
            }
         }
      }
   }

   /** Unlike a player's corpse it follows the ground: it falls when the block below it goes. */
   private void fall() {
      if (this.isInWater() || this.isInLava()) {
         this.setDeltaMovement(this.getDeltaMovement().multiply(0.8, 0.8, 0.8).add(0.0, -0.01, 0.0));
      } else {
         this.applyGravity();
      }

      if (!this.onGround() || (this.tickCount + this.getId()) % 4 == 0) {
         this.move(MoverType.SELF, this.getDeltaMovement());
         this.setDeltaMovement(this.getDeltaMovement().multiply(0.6, this.onGround() ? 0.0 : 0.98, 0.6));
      }
   }

   /** Everything it carried would be lost in the void. It comes back to where it last lay, and stays in the air if the ground is gone. */
   @Override
   protected void onBelowWorld() {
      if (this.level() instanceof ServerLevel level) {
         Vec3 back = this.lastGround != null ? this.lastGround : this.position();
         back = new Vec3(back.x, Math.max(back.y, level.getMinBuildHeight() + 1), back.z);
         this.setDeltaMovement(Vec3.ZERO);
         this.setPos(back);
         CorpsePlacement.findSafePosition(level, this, back).ifPresent(this::setPos);
         this.setNoGravity(!CorpsePlacement.isSafeAndSupported(level, this));
      }
   }

   @Override
   protected double getDefaultGravity() {
      return 0.04;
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
         GraveMarkerBlockEntity grave = Burial.mayFinish(player, this) ? this.placeGrave(level, player) : null;
         if (grave != null) {
            this.discard();
            Burial.finish(level, grave, player);
         }
      } else if (this.digging.wasSingleClick()) {
         this.digger = null;
         if (!this.belongings.isEmpty() && player.canInteractWithEntity(this, 1.0)) {
            this.open(player);
         }
      }
   }

   @Nullable
   private GraveMarkerBlockEntity placeGrave(ServerLevel level, @Nullable ServerPlayer digger) {
      GraveMarkerBlockEntity grave = Burial.makeGrave(level, this.blockPosition(), this.ownerUuid, GraveStyle.PET, digger);
      if (grave != null) {
         grave.transferFrom(this.belongings, this.nothingWorn, this.noOrigins);
         grave.copyOwnerAndDeathMetadata(this.ownerUuid, this.petName.getString(), this.deathCauseText, this.deathEpochSec);
         boolean known = !this.together.getString().isEmpty();
         grave.dug(digger, known ? new Component[]{Component.empty(), this.petName, this.together} : new Component[]{Component.empty(), this.petName});
      }

      return grave;
   }

   /** A saddle someone has taken out must not stay on the body. */
   private void takeOffWhatIsGone() {
      CompoundTag pet = this.pet;
      boolean saddle = pet.contains("SaddleItem") && !this.belongings.hasAnyMatching(stack -> stack.is(Items.SADDLE));
      boolean armor = pet.contains("body_armor_item")
         && ItemStack.parse(this.registryAccess(), pet.getCompound("body_armor_item"))
            .filter(worn -> !this.belongings.hasAnyMatching(stack -> stack.is(worn.getItem())))
            .isPresent();
      boolean chest = pet.getBoolean("ChestedHorse") && !this.belongings.hasAnyMatching(stack -> stack.is(Items.CHEST));
      if (saddle || armor || chest) {
         CompoundTag changed = pet.copy();
         if (saddle) {
            changed.remove("SaddleItem");
         }

         if (armor) {
            changed.remove("body_armor_item");
         }

         if (chest) {
            changed.remove("ChestedHorse");
         }

         this.setPet(changed);
      }
   }

   private long remainingLockSeconds(ServerPlayer player) {
      long lock = PlayerCorpseConfig.OWNER_ONLY_LOOT_SECONDS.get();
      return lock <= 0L || this.ownerUuid == null || player.getUUID().equals(this.ownerUuid) || player.hasPermissions(2)
         ? 0L
         : Math.max(0L, lock - (long)this.getAge(0.0F) / 20L);
   }

   @Override
   public InteractionResult interact(Player player, InteractionHand hand) {
      if (hand != InteractionHand.MAIN_HAND) {
         return InteractionResult.PASS;
      }

      if (player instanceof ServerPlayer serverPlayer && this.level() instanceof ServerLevel level) {
         long locked = this.remainingLockSeconds(serverPlayer);
         if (locked > 0L) {
            serverPlayer.displayClientMessage(Component.translatable("playercorpse.protected", locked).withStyle(ChatFormatting.RED), true);
         } else if (Burial.wantsToDig(player, player.getItemInHand(hand))) {
            this.digger = serverPlayer;
            this.digging.click();
            Burial.digOnce(level, this);
         } else if (!this.belongings.isEmpty()) {
            this.open(serverPlayer);
         }
      }

      return InteractionResult.sidedSuccess(this.level().isClientSide());
   }

   private void open(ServerPlayer player) {
      if (player.isShiftKeyDown() && PlayerCorpseConfig.QUICK_RESTORE_ON_SNEAK.get()) {
         if (PlayerCorpseNetworking.quickRestoreAll(player, this.nothingWorn, this.belongings, this.noOrigins) > 0) {
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.75F, 1.0F);
         }

         return;
      }

      player.openMenu(
         new SimpleMenuProvider(
            (id, inventory, p) -> new PlayerCorpseMenu(PlayerCorpseMenus.CORPSE_MENU.get(), id, inventory, this.nothingWorn, this.belongings, this.noOrigins), this.petName
         )
      );
   }

   @Override
   public void handleEntityEvent(byte id) {
      if (id == Burial.DIG_EVENT) {
         this.digging.click();
      } else {
         super.handleEntityEvent(id);
      }
   }

   /** Nothing to take and no shovel in hand: clicks go through to whatever is behind it. */
   @Override
   public boolean isPickable() {
      return !this.entityData.get(DATA_EMPTY) || this.level().isClientSide() && this.entityData.get(DATA_DIGGABLE) && LocalHands.wantToDig();
   }

   @Override
   public boolean hurt(DamageSource source, float amount) {
      return false;
   }

   @Override
   public boolean isInvulnerableTo(DamageSource source) {
      return true;
   }

   @Override
   protected MovementEmission getMovementEmission() {
      return MovementEmission.NONE;
   }

   @Override
   public AABB getBoundingBoxForCulling() {
      return this.getBoundingBox().inflate(1.5);
   }

   @Override
   public void remove(RemovalReason reason) {
      if (reason.shouldDestroy() && !this.level().isClientSide()) {
         for (SimpleContainer container : new SimpleContainer[]{this.belongings, this.nothingWorn}) {
            for (ItemStack stack : container.removeAllItems()) {
               this.level().addFreshEntity(new ItemEntity(this.level(), this.getX(), this.getY(), this.getZ(), stack));
            }
         }
      }

      super.remove(reason);
   }

   @Override
   protected void addAdditionalSaveData(CompoundTag tag) {
      SavedItems.save(tag, this.belongings, this.noOrigins, this.nothingWorn, this.registryAccess());
      tag.put("Pet", this.pet);
      tag.putFloat("Length", this.entityData.get(DATA_LENGTH));
      tag.putFloat("Thickness", this.entityData.get(DATA_THICKNESS));
      tag.putLong("Died", this.entityData.get(DATA_DIED));
      Vector3f stood = this.getStoodAt();
      tag.putFloat("StoodX", stood.x);
      tag.putFloat("StoodZ", stood.z);
      if (this.lastGround != null) {
         tag.putDouble("GroundX", this.lastGround.x);
         tag.putDouble("GroundY", this.lastGround.y);
         tag.putDouble("GroundZ", this.lastGround.z);
      }

      if (this.ownerUuid != null) {
         tag.putUUID("OwnerUUID", this.ownerUuid);
      }

      tag.putString("PetName", Component.Serializer.toJson(this.petName, this.registryAccess()));
      tag.putString("Together", Component.Serializer.toJson(this.together, this.registryAccess()));
      tag.putString("DeathCauseText", this.deathCauseText);
      tag.putLong("DeathEpochSec", this.deathEpochSec);
   }

   @Override
   protected void readAdditionalSaveData(CompoundTag tag) {
      SavedItems.load(tag, this.belongings, this.noOrigins, this.nothingWorn, this.registryAccess());
      this.setPet(tag.getCompound("Pet"));
      this.entityData.set(DATA_LENGTH, Mth.clamp(tag.getFloat("Length"), 0.2F, PetCorpses.MAX_SIZE));
      this.entityData.set(DATA_THICKNESS, Mth.clamp(tag.getFloat("Thickness"), 0.1F, PetCorpses.MAX_SIZE));
      this.entityData.set(DATA_DIED, tag.getLong("Died"));
      this.entityData.set(DATA_STOOD, new Vector3f(tag.getFloat("StoodX"), 0.0F, tag.getFloat("StoodZ")));
      this.entityData.set(DATA_EMPTY, this.belongings.isEmpty());
      this.lastGround = tag.contains("GroundY") ? new Vec3(tag.getDouble("GroundX"), tag.getDouble("GroundY"), tag.getDouble("GroundZ")) : null;
      this.ownerUuid = tag.hasUUID("OwnerUUID") ? tag.getUUID("OwnerUUID") : null;
      this.petName = PetCorpses.readText(tag.getString("PetName"), this.registryAccess());
      this.together = PetCorpses.readText(tag.getString("Together"), this.registryAccess());
      this.deathCauseText = tag.getString("DeathCauseText");
      this.deathEpochSec = tag.getLong("DeathEpochSec");
   }
}
