package com.playercorpse;

import com.playercorpse.entity.PlayerCorpseEntity;
import java.util.Arrays;
import java.util.stream.IntStream;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;

/**
 * Saves the items of corpses and graves together with their slot number. Up to 2.1.1 they were saved without it, and
 * loading moved everything up into the first free slots and merged partial stacks, so items no longer matched
 * GeneralOriginalSlots and armor ended up in the wrong slot.
 */
public final class SavedItems {
   private static final String SLOT_KEY = "Slot";
   private static final String ORIGINAL_SLOTS_KEY = "GeneralOriginalSlots";

   private SavedItems() {
   }

   public static void save(CompoundTag tag, SimpleContainer general, int[] originalSlots, SimpleContainer equipment, Provider registries) {
      tag.put("Items", toList(general, registries));
      tag.put("Equipment", toList(equipment, registries));
      tag.putIntArray(ORIGINAL_SLOTS_KEY, originalSlots);
   }

   public static void load(CompoundTag tag, SimpleContainer general, int[] originalSlots, SimpleContainer equipment, Provider registries) {
      int[] savedOriginalSlots = tag.getIntArray(ORIGINAL_SLOTS_KEY);
      if (savedOriginalSlots.length == originalSlots.length) {
         System.arraycopy(savedOriginalSlots, 0, originalSlots, 0, originalSlots.length);
      } else {
         Arrays.fill(originalSlots, -1);
      }

      loadGeneral(general, originalSlots, tag.getList("Items", Tag.TAG_COMPOUND), registries);
      loadEquipment(equipment, tag.getList("Equipment", Tag.TAG_COMPOUND), registries);
   }

   private static ListTag toList(SimpleContainer container, Provider registries) {
      ListTag list = new ListTag();

      for (int slot = 0; slot < container.getContainerSize(); slot++) {
         ItemStack stack = container.getItem(slot);
         if (!stack.isEmpty()) {
            CompoundTag itemTag = new CompoundTag();
            itemTag.putByte(SLOT_KEY, (byte)slot);
            list.add(stack.save(registries, itemTag));
         }
      }

      return list;
   }

   /**
    * A list without slot numbers still has the order of the corpse slots. As long as nothing was taken out, each item
    * therefore belongs to the next slot with a known origin. Otherwise the origins cannot be matched any more and are
    * dropped, so the items simply go to free slots.
    */
   private static void loadGeneral(SimpleContainer general, int[] originalSlots, ListTag list, Provider registries) {
      int[] slotsWithOrigin = IntStream.range(0, originalSlots.length).filter(slot -> originalSlots[slot] >= 0).toArray();
      boolean oldFormat = isWithoutSlots(list);
      boolean originsMatch = slotsWithOrigin.length == list.size();
      if (oldFormat && !originsMatch) {
         Arrays.fill(originalSlots, -1);
      }

      general.clearContent();

      for (int i = 0; i < list.size(); i++) {
         CompoundTag itemTag = list.getCompound(i);
         int slot = !oldFormat ? slotOf(itemTag) : originsMatch ? slotsWithOrigin[i] : i;
         place(general, slot, ItemStack.parseOptional(registries, itemTag));
      }
   }

   /** Items without a slot number go where they can be worn. Anything else can only have been in the offhand. */
   private static void loadEquipment(SimpleContainer equipment, ListTag list, Provider registries) {
      boolean oldFormat = isWithoutSlots(list);
      equipment.clearContent();

      for (int i = 0; i < list.size(); i++) {
         CompoundTag itemTag = list.getCompound(i);
         ItemStack stack = ItemStack.parseOptional(registries, itemTag);
         int slot = oldFormat ? PlayerCorpseEntity.equipmentContainerIndex(wornSlot(stack)) : slotOf(itemTag);
         place(equipment, slot >= 0 ? slot : PlayerCorpseEntity.equipmentContainerIndex(EquipmentSlot.OFFHAND), stack);
      }
   }

   private static EquipmentSlot wornSlot(ItemStack stack) {
      EquipmentSlot customSlot = stack.getEquipmentSlot();
      if (customSlot != null) {
         return customSlot;
      }

      Equipable equipable = Equipable.get(stack);
      return equipable != null ? equipable.getEquipmentSlot() : EquipmentSlot.OFFHAND;
   }

   private static boolean isWithoutSlots(ListTag list) {
      return !list.isEmpty() && !list.getCompound(0).contains(SLOT_KEY);
   }

   private static int slotOf(CompoundTag itemTag) {
      return itemTag.contains(SLOT_KEY) ? itemTag.getByte(SLOT_KEY) & 255 : -1;
   }

   /** Never drops an item: if the slot is unusable, the first free one is taken. */
   private static void place(SimpleContainer container, int slot, ItemStack stack) {
      if (slot >= 0 && slot < container.getContainerSize() && container.getItem(slot).isEmpty()) {
         container.setItem(slot, stack);
      } else {
         container.addItem(stack);
      }
   }
}
