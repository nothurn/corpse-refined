package com.playercorpse;

import com.google.gson.JsonParseException;
import com.playercorpse.entity.PetCorpseEntity;
import com.playercorpse.registry.PlayerCorpseEntities;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.items.IItemHandler;

/** Tamed animals leave a body behind, and it is remembered since when they belonged to their owner. */
public final class PetCorpses {
   public static final float MAX_SIZE = 3.0F;
   private static final TagKey<EntityType<?>> LEFT_OUT = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("playercorpse", "no_pet_corpse"));
   private static final String SINCE_DAY = "playercorpse_since_day_time";
   private static final String SINCE_TICK = "playercorpse_since_game_time";
   /** Set if the animal was tamed before this mod was there to see it. */
   private static final String SINCE_EARLIER = "playercorpse_since_earlier";
   private static final long DAY = 24000L;
   private final Map<Entity, Dying> dying = new WeakHashMap<>();

   /** What the animal looked like and carried before the game started to take it apart. */
   private record Dying(CompoundTag look, List<ItemStack> belongings) {
   }

   private static boolean isPet(Entity entity) {
      return entity instanceof Animal
         && entity instanceof OwnableEntity owned
         && owned.getOwnerUUID() != null
         && (!(entity instanceof TamableAnimal tame) || tame.isTame())
         && !entity.getType().is(LEFT_OUT);
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public void onTame(AnimalTameEvent event) {
      if (!event.getAnimal().level().isClientSide()) {
         remember(event.getAnimal(), false);
      }
   }

   @SubscribeEvent
   public void onJoin(EntityJoinLevelEvent event) {
      if (!event.getLevel().isClientSide() && isPet(event.getEntity()) && !event.getEntity().getPersistentData().contains(SINCE_TICK)) {
         // Born to tamed parents, or tamed before the mod was installed
         remember(event.getEntity(), event.loadedFromDisk());
      }
   }

   private static void remember(Entity pet, boolean earlier) {
      CompoundTag data = pet.getPersistentData();
      data.putLong(SINCE_DAY, pet.level().getDayTime());
      data.putLong(SINCE_TICK, pet.level().getGameTime());
      if (earlier) {
         data.putBoolean(SINCE_EARLIER, true);
      } else {
         data.remove(SINCE_EARLIER);
      }
   }

   /** Nights slept through count as well, and so does time in worlds where the sun stands still. */
   private static Component together(Entity pet) {
      CompoundTag data = pet.getPersistentData();
      if (!data.contains(SINCE_TICK)) {
         return Component.empty();
      }

      long days = Math.max(pet.level().getDayTime() - data.getLong(SINCE_DAY), pet.level().getGameTime() - data.getLong(SINCE_TICK)) / DAY;
      if (days < 1L) {
         return Component.empty();
      }

      return data.getBoolean(SINCE_EARLIER)
         ? Component.translatable("playercorpse.grave.days_more", days)
         : days == 1L ? Component.translatable("playercorpse.grave.day") : Component.translatable("playercorpse.grave.days", days);
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public void onDeath(LivingDeathEvent event) {
      LivingEntity pet = event.getEntity();
      if (pet.level().isClientSide() || !PlayerCorpseConfig.PET_CORPSES_ENABLED.get() || !isPet(pet) || event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)
         || pet.getBbWidth() > MAX_SIZE || pet.getBbHeight() > MAX_SIZE) {
         return;
      }

      List<ItemStack> belongings = new ArrayList<>();
      IItemHandler carried = pet.getCapability(Capabilities.ItemHandler.ENTITY);
      if (carried != null) {
         for (int i = 0; i < carried.getSlots(); i++) {
            belongings.add(carried.getStackInSlot(i).copy());
         }
      }

      for (EquipmentSlot slot : EquipmentSlot.values()) {
         belongings.add(pet.getItemBySlot(slot).copy());
      }

      if (pet instanceof AbstractChestedHorse chested && chested.hasChest()) {
         belongings.add(new ItemStack(Items.CHEST));
      }

      belongings.removeIf(ItemStack::isEmpty);

      this.dying.put(pet, new Dying(look(pet), belongings));
   }

   /** Everything the renderer needs and nothing that only matters to a living animal. */
   private static CompoundTag look(LivingEntity pet) {
      CompoundTag tag = pet.saveWithoutId(new CompoundTag());
      tag.putString("id", EntityType.getKey(pet.getType()).toString());
      for (String key : List.of("Items", "Brain", "Passengers", "leash", "Leash", "active_effects", "Motion", "UUID", "Pos", "Rotation", "Fire", "HurtTime", "DeathTime", "Sitting", "CustomNameVisible", "AngerTime", "AngryAt")) {
         tag.remove(key);
      }

      tag.putFloat("Health", 1.0F);
      return tag;
   }

   private static boolean takeOne(List<ItemStack> belongings, ItemStack stack) {
      for (Iterator<ItemStack> own = belongings.iterator(); own.hasNext();) {
         if (ItemStack.matches(own.next(), stack)) {
            own.remove();
            return true;
         }
      }

      return false;
   }

   /** Last, so other mods have had their say about what drops. */
   @SubscribeEvent(priority = EventPriority.LOWEST)
   public void onDrops(LivingDropsEvent event) {
      LivingEntity pet = event.getEntity();
      Dying before = this.dying.remove(pet);
      if (before == null || !(pet.level() instanceof ServerLevel level) || !(pet instanceof OwnableEntity owned) || owned.getOwnerUUID() == null) {
         return;
      }

      PetCorpseEntity corpse = PlayerCorpseEntities.PET_CORPSE.get().create(level);
      if (corpse == null) {
         return;
      }

      float length = Mth.clamp(Math.max(pet.getBbHeight(), pet.getBbWidth()), 0.3F, MAX_SIZE);
      float thickness = Mth.clamp(pet.getBbWidth() * 0.6F, 0.2F, 1.0F);
      corpse.setYRot(pet.yBodyRot);
      corpse.setPet(before.look(), length, thickness, Vec3.ZERO, owned.getOwnerUUID(), pet.getName(), together(pet), event.getSource().getLocalizedDeathMessage(pet).getString());
      layDown(level, pet, corpse);

      List<ItemEntity> taken = new ArrayList<>();
      for (ItemEntity drop : event.getDrops()) {
         if (takeOne(before.belongings(), drop.getItem()) && corpse.layIn(drop.getItem())) {
            taken.add(drop);
         }
      }

      // Without mob loot the game keeps its armor, and it would be gone together with the animal
      ItemStack armor = pet.getItemBySlot(EquipmentSlot.BODY);
      boolean keptArmor = !armor.isEmpty()
         && !level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)
         && !EnchantmentHelper.has(armor, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)
         && corpse.layIn(armor);

      if (!level.addFreshEntity(corpse)) {
         // Another mod does not want it here. Nothing has been taken from the drops yet, so everything falls as it always did
         return;
      }

      event.getDrops().removeAll(taken);
      if (keptArmor) {
         pet.setItemSlot(EquipmentSlot.BODY, ItemStack.EMPTY);
      }

      // The body lies there now; without this the game would tip the animal over a second time and let it go up in smoke
      level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> {
         if (!pet.isRemoved() && pet.isDeadOrDying()) {
            if (pet instanceof Animal animal && animal.isLeashed()) {
               animal.dropLeash(true, true);
            }

            pet.remove(Entity.RemovalReason.KILLED);
         }
      }));
   }

   /** It tips over to one side. If a wall is there it takes the other one, and if there is no room at all it sinks down where it stands. */
   private static void layDown(ServerLevel level, LivingEntity pet, PetCorpseEntity corpse) {
      float yaw = pet.yBodyRot * Mth.DEG_TO_RAD;
      double away = pet.getBbHeight() / 2.0;
      int first = level.getRandom().nextBoolean() ? 1 : -1;
      for (int side : new int[]{first, -first, 0}) {
         Vec3 offset = new Vec3(Mth.cos(yaw) * away * side, 0.0, Mth.sin(yaw) * away * side);
         corpse.setPos(pet.position().add(offset));
         if (CorpsePlacement.isSafe(level, corpse) || side == 0 && level.noCollision(corpse, corpse.getBoundingBox().deflate(0.05))) {
            corpse.setStoodAt(offset.reverse());
            return;
         }
      }

      corpse.setPos(CorpsePlacement.findSafePosition(level, corpse, pet.position()).orElse(pet.position()));
   }

   public static Component readText(String json, HolderLookup.Provider registries) {
      try {
         Component text = json.isEmpty() ? null : Component.Serializer.fromJson(json, registries);
         return text != null ? text : Component.empty();
      } catch (JsonParseException e) {
         return Component.empty();
      }
   }
}
