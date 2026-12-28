package com.playercorpse;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;

/**
 * What a client has to know to draw a dead animal: the same data it would be sent about the living one. That way every
 * animal looks right, also those from other mods and those whose saddle is only known to the server.
 */
public final class PetLook {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final int END = 255;

   private PetLook() {
   }

   /** Empty if the saved animal cannot be read, maybe because its mod is gone or was changed. Nothing is drawn then, but its things are still there. */
   public static CompoundTag of(ServerLevel level, CompoundTag pet) {
      try {
         return read(level, pet);
      } catch (RuntimeException exception) {
         LOGGER.warn("[PlayerCorpse] The look of a dead {} could not be read", pet.getString("id"), exception);
         return new CompoundTag();
      }
   }

   private static CompoundTag read(ServerLevel level, CompoundTag pet) {
      CompoundTag look = new CompoundTag();
      if (!(EntityType.create(pet, level).orElse(null) instanceof LivingEntity animal)) {
         return look;
      }

      look.putString("Type", EntityType.getKey(animal.getType()).toString());
      RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
      try {
         List<SynchedEntityData.DataValue<?>> values = animal.getEntityData().getNonDefaultValues();
         if (values != null) {
            values.forEach(value -> value.write(buffer));
         }

         buffer.writeByte(END);
         byte[] data = new byte[buffer.readableBytes()];
         buffer.readBytes(data);
         look.putByteArray("Data", data);
      } finally {
         buffer.release();
      }

      ListTag worn = new ListTag();
      for (EquipmentSlot slot : EquipmentSlot.values()) {
         ItemStack stack = animal.getItemBySlot(slot);
         if (!stack.isEmpty()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Slot", slot.getName());
            entry.put("Item", stack.save(level.registryAccess()));
            worn.add(entry);
         }
      }

      look.put("Worn", worn);
      look.putFloat("Scale", animal.getScale());
      return look;
   }

   /** Never added to the world, only drawn. */
   @Nullable
   public static LivingEntity make(Level level, CompoundTag look) {
      if (!(EntityType.byString(look.getString("Type")).map(type -> type.create(level)).orElse(null) instanceof LivingEntity animal)) {
         return null;
      }

      RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(look.getByteArray("Data")), level.registryAccess(), ConnectionType.NEOFORGE);
      List<SynchedEntityData.DataValue<?>> values = new ArrayList<>();
      int id;
      while (buffer.isReadable() && (id = buffer.readUnsignedByte()) != END) {
         values.add(SynchedEntityData.DataValue.read(buffer, id));
      }

      animal.getEntityData().assignValues(values);
      for (Tag tag : look.getList("Worn", Tag.TAG_COMPOUND)) {
         CompoundTag entry = (CompoundTag)tag;
         ItemStack.parse(level.registryAccess(), entry.getCompound("Item")).ifPresent(stack -> animal.setItemSlot(EquipmentSlot.byName(entry.getString("Slot")), stack));
      }

      AttributeInstance scale = animal.getAttribute(Attributes.SCALE);
      if (scale != null && look.getFloat("Scale") > 0.0F) {
         scale.setBaseValue(look.getFloat("Scale"));
      }

      animal.setOnGround(true);
      return animal;
   }
}
