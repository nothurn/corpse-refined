package com.playercorpse;

import com.mojang.logging.LogUtils;
import com.playercorpse.block.GraveMarkerBlock;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.entity.DeathCauseCategory;
import com.playercorpse.entity.PlayerCorpseEntity;
import com.playercorpse.registry.PlayerCorpseEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.slf4j.Logger;

public final class PlayerCorpseEvents {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final double LYING_BODY_HALF_LENGTH = 0.9;
   private static final Map<UUID, Map<ItemStack, Integer>> PENDING_ORIGINAL_SLOTS = new HashMap<>();
   private static final Map<UUID, ItemStack> PENDING_HELD_ITEMS = new HashMap<>();

   @SubscribeEvent
   public void onLivingDeath(LivingDeathEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide()) {
         Inventory inventory = player.getInventory();
         Map<ItemStack, Integer> slotByStack = new IdentityHashMap<>();

         for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
               slotByStack.put(stack, i);
            }
         }

         PENDING_ORIGINAL_SLOTS.put(player.getUUID(), slotByStack);
         PENDING_HELD_ITEMS.put(player.getUUID(), player.getMainHandItem().copy());
      }
   }

   @SubscribeEvent
   public void onLivingDrops(LivingDropsEvent event) {
      if (!event.getEntity().level().isClientSide() && event.getEntity() instanceof ServerPlayer player) {
         Map var27 = PENDING_ORIGINAL_SLOTS.remove(player.getUUID());
         ItemStack heldItemAtDeath = PENDING_HELD_ITEMS.remove(player.getUUID());
         if ((Boolean)PlayerCorpseConfig.ENABLED.get() && !event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)) {
            List<ItemStack> drops = new ArrayList<>();
            List<Integer> dropOriginalSlots = new ArrayList<>();

            for (ItemEntity itemEntity : event.getDrops()) {
               ItemStack stack = itemEntity.getItem();
               if (!stack.isEmpty()) {
                  drops.add(stack.copy());
                  Integer originalSlot = var27 != null ? (Integer)var27.get(stack) : null;
                  dropOriginalSlots.add(originalSlot != null ? originalSlot : -1);
               }
            }

            if (!drops.isEmpty()) {
               ServerLevel level = player.serverLevel();
               BlockPos deathPos = player.blockPosition();
               float yaw = player.getYRot();
               float yawRadians = yaw * (float) (Math.PI / 180.0);
               double forwardX = -Mth.sin(yawRadians);
               double forwardZ = Mth.cos(yawRadians);
               Vec3 preferredPosition = new Vec3(
                  deathPos.getX() + 0.5 - forwardX * LYING_BODY_HALF_LENGTH,
                  deathPos.getY(),
                  deathPos.getZ() + 0.5 - forwardZ * LYING_BODY_HALF_LENGTH
               );
               PlayerCorpseEntity corpse = new PlayerCorpseEntity((EntityType<? extends PlayerCorpseEntity>)PlayerCorpseEntities.PLAYER_CORPSE.get(), level);
               corpse.setYRot(yaw);
               corpse.setYHeadRot(yaw);
               corpse.setYBodyRot(yaw);
               Vec3 spawnPosition = CorpsePlacement.findSafePosition(level, corpse, preferredPosition).orElse(preferredPosition);
               corpse.setPos(spawnPosition.x, spawnPosition.y, spawnPosition.z);
               corpse.anchorHere();
               if (spawnPosition.distanceToSqr(preferredPosition) > 1.0E-6) {
                  LOGGER.warn(
                     "[PlayerCorpse] Moved corpse {} from unsafe death placement {} to safe position {}",
                     corpse.getId(), preferredPosition, spawnPosition
                  );
               } else if (!CorpsePlacement.isSafe(level, corpse)) {
                  LOGGER.error(
                     "[PlayerCorpse] No dry collision-free placement found near {} for corpse {}; using the death position as a last resort",
                     preferredPosition, corpse.getId()
                  );
               }

               corpse.setOwner(player.getUUID(), player.getGameProfile().getName());
               corpse.setDeathCauseCategory(DeathCauseCategory.fromDamageSource(event.getSource()));
               // Optional zero-dependency bridge with The Crooked Crawler: if player was ripped in half at the waist
               // within the last 20 ticks, mark the real lootable PlayerCorpseEntity as bisected!
               CompoundTag persistent = player.getPersistentData();
               if (persistent.contains("crookedcrawler_bisected_tick")) {
                  long bisectedTick = persistent.getLong("crookedcrawler_bisected_tick");
                  float ripX = persistent.getFloat("crookedcrawler_bisected_rx");
                  float ripZ = persistent.getFloat("crookedcrawler_bisected_rz");
                  persistent.remove("crookedcrawler_bisected_tick");
                  persistent.remove("crookedcrawler_bisected_rx");
                  persistent.remove("crookedcrawler_bisected_rz");
                  long age = level.getGameTime() - bisectedTick;
                  if (age >= 0L && age <= 20L) {
                     int seed = level.getRandom().nextInt(1_000_000);
                     corpse.setBisected(true, ripX, ripZ, seed);
                     corpse.setBodyPose(CorpsePose.fromCrawler(level, persistent.getCompound(CorpsePose.FROM_CRAWLER), spawnPosition, ripX, ripZ, seed), 0);
                  }
                  persistent.remove(CorpsePose.FROM_CRAWLER);
               }
               if (corpse.getBodyPose() == null) {
                  corpse.setBodyPose(fall(level, player, event.getSource(), spawnPosition), 0);
               }
               if (heldItemAtDeath != null && !heldItemAtDeath.isEmpty()) {
                  corpse.setHeldItemForRender(heldItemAtDeath);
               }

               int nextFallbackSlot = 0;
               List<ItemEntity> overflowDrops = new ArrayList<>();

               for (int i = 0; i < drops.size(); i++) {
                  ItemStack stack = drops.get(i);
                  int originalSlot = dropOriginalSlots.get(i);
                  // Only what was worn goes into the equipment slots: a spare helmet in the inventory used to take
                  // the place of the worn one. The item type only decides for drops of unknown origin.
                  int equipmentIndex = originalSlot >= 0
                     ? PlayerCorpseEntity.equipmentIndexForPlayerInventorySlot(originalSlot)
                     : PlayerCorpseEntity.equipmentContainerIndex(player.getEquipmentSlotForItem(stack));
                  if (equipmentIndex >= 0 && corpse.getEquipment().getItem(equipmentIndex).isEmpty()) {
                     corpse.getEquipment().setItem(equipmentIndex, stack);
                  } else {
                     int targetSlot = originalSlot >= 0 ? PlayerCorpseEntity.generalSlotForPlayerInventorySlot(originalSlot) : -1;
                     if (targetSlot < 0 || !corpse.getInventory().getItem(targetSlot).isEmpty()) {
                        while (nextFallbackSlot < 36 && !corpse.getInventory().getItem(nextFallbackSlot).isEmpty()) {
                           nextFallbackSlot++;
                        }

                        targetSlot = nextFallbackSlot;
                     }

                     if (targetSlot >= 36) {
                        overflowDrops.add(new ItemEntity(level, spawnPosition.x, spawnPosition.y + 0.5, spawnPosition.z, stack));
                     } else {
                        corpse.getInventory().setItem(targetSlot, stack);
                        // Recovery fix (2026-08-11): originalSlot is read from Inventory.getContainerSize()'s
                        // FULL 41-slot space (36 general + 4 armor + 1 offhand - confirmed against the real
                        // decompiled Inventory source, compartments = [items(36), armor(4), offhand(1)]), not
                        // just the 36-slot general range generalSlotForPlayerInventorySlot() validates above.
                        // A worn armor/offhand item (raw index 36-40) that gets displaced into THIS general
                        // branch - e.g. a spare item of the same equipment type claimed the corpse's equipment
                        // slot first - would otherwise store that raw 36-40 index as its "original slot".
                        // PlayerCorpseMenu.menuSlotForPlayerInventoryIndex() already treats >=36 as invalid
                        // (returns -1), but PlayerCorpseNetworking.restoreToOriginalSlots() only checked >= 0
                        // and called serverPlayer.getInventory().setItem(originalSlot, ...) directly - for a
                        // stored value in 36-40 that writes straight into the player's live armor/offhand slot
                        // instead of their general inventory. Clamp to -1 here so no consumer ever sees an
                        // out-of-range value in the first place.
                        corpse.setGeneralOriginalSlot(targetSlot, originalSlot >= 0 && originalSlot < 36 ? originalSlot : -1);
                     }
                  }
               }

               corpse.syncEquipmentDisplay();
               if (!level.addFreshEntity(corpse)) {
                  LOGGER.warn("[PlayerCorpse] Corpse spawn was rejected at {}; keeping the original drops", spawnPosition);
                  return;
               }

               event.getDrops().clear();
               overflowDrops.forEach(level::addFreshEntity);
               PlayerCorpseCorpseTracker.setActiveCorpse(player, level, corpse);
               String deathCause = event.getSource().getLocalizedDeathMessage(player).getString();
               corpse.setDeathDetails(deathCause, System.currentTimeMillis() / 1000L);
               PlayerCorpseDeathHistory.record(level, player, corpse, deathCause);
               if (PlayerCorpseConfig.LOYAL_DOG_ENABLED.get()) {
                  GuardCorpseGoal.call(level, player, corpse);
               }
            }
         }
      }
   }

   /** The body goes on from how the player stood and moved, pushed away from whatever struck them. */
   private static Fall fall(ServerLevel level, ServerPlayer player, DamageSource source, Vec3 safe) {
      Vec3 from = source.getSourcePosition();
      Vec3 push = from != null && from.distanceToSqr(player.position()) > 1.0E-4 ? player.position().subtract(from) : null;
      boolean flat = player.isSleeping() || player.isVisuallySwimming() || player.isFallFlying();
      return CorpsePose.collapse(level, player.position(), player.yBodyRot, flat, player.getKnownMovement(), push, level.getRandom(), safe);
   }

   @SubscribeEvent
   public void onWolfJoins(EntityJoinLevelEvent event) {
      if (!event.getLevel().isClientSide() && event.getEntity() instanceof Wolf wolf) {
         wolf.goalSelector.addGoal(3, new GuardCorpseGoal(wolf));
      }
   }

   /** The owner protection of a grave also counts for breaking it, not only for opening it. */
   @SubscribeEvent
   public void onGraveBreak(BlockEvent.BreakEvent event) {
      if (event.getPlayer() instanceof ServerPlayer player && event.getLevel().getBlockEntity(event.getPos()) instanceof GraveMarkerBlockEntity grave) {
         long lockedSeconds = grave.getRemainingOwnerLockSeconds(player);
         if (lockedSeconds > 0L) {
            event.setCanceled(true);
            player.displayClientMessage(GraveMarkerBlock.protectedMessage(lockedSeconds), true);
         }
      }
   }
}
