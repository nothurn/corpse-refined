package com.playercorpse;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedData.Factory;

/** Remembers which corpse the HUD arrow of each player points at, so it survives a restart. */
public class PlayerCorpseTrackerData extends SavedData {
   private static final String DATA_NAME = "playercorpse_tracked_corpses";
   private static final Factory<PlayerCorpseTrackerData> FACTORY = new Factory<>(PlayerCorpseTrackerData::new, PlayerCorpseTrackerData::load);
   private final Map<UUID, TrackedCorpse> corpses = new HashMap<>();

   public static PlayerCorpseTrackerData get(MinecraftServer server) {
      return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
   }

   @Nullable
   public TrackedCorpse get(UUID owner) {
      return this.corpses.get(owner);
   }

   public void put(UUID owner, TrackedCorpse corpse) {
      if (!corpse.equals(this.corpses.put(owner, corpse))) {
         this.setDirty();
      }
   }

   public void remove(UUID owner) {
      if (this.corpses.remove(owner) != null) {
         this.setDirty();
      }
   }

   private static PlayerCorpseTrackerData load(CompoundTag tag, Provider registries) {
      PlayerCorpseTrackerData data = new PlayerCorpseTrackerData();
      ListTag list = tag.getList("Corpses", 10);

      for (int i = 0; i < list.size(); i++) {
         CompoundTag entry = list.getCompound(i);
         ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("Dimension"));
         if (dimension != null && entry.hasUUID("Owner") && entry.hasUUID("Corpse")) {
            data.corpses.put(
               entry.getUUID("Owner"),
               new TrackedCorpse(
                  ResourceKey.create(Registries.DIMENSION, dimension),
                  entry.getUUID("Corpse"),
                  entry.getDouble("X"),
                  entry.getDouble("Y"),
                  entry.getDouble("Z"),
                  entry.contains("Carried") ? Place.load(entry.getCompound("Carried")) : null
               )
            );
         }
      }

      return data;
   }

   @Override
   public CompoundTag save(CompoundTag tag, Provider registries) {
      ListTag list = new ListTag();

      for (Entry<UUID, TrackedCorpse> corpse : this.corpses.entrySet()) {
         TrackedCorpse tracked = corpse.getValue();
         CompoundTag entry = new CompoundTag();
         entry.putUUID("Owner", corpse.getKey());
         entry.putUUID("Corpse", tracked.corpse());
         entry.putString("Dimension", tracked.dimension().location().toString());
         entry.putDouble("X", tracked.x());
         entry.putDouble("Y", tracked.y());
         entry.putDouble("Z", tracked.z());
         if (tracked.carried() != null) {
            entry.put("Carried", tracked.carried().save());
         }

         list.add(entry);
      }

      tag.put("Corpses", list);
      return tag;
   }

   /** @param carried where the corpse is by now if something took it to another dimension, else null. The rest stays where the player died. */
   public record TrackedCorpse(ResourceKey<Level> dimension, UUID corpse, double x, double y, double z, @Nullable Place carried) {
   }

   public record Place(ResourceKey<Level> dimension, double x, double y, double z) {
      @Nullable
      private static Place load(CompoundTag tag) {
         ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
         return dimension == null
            ? null
            : new Place(ResourceKey.create(Registries.DIMENSION, dimension), tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
      }

      private CompoundTag save() {
         CompoundTag tag = new CompoundTag();
         tag.putString("Dimension", this.dimension.location().toString());
         tag.putDouble("X", this.x);
         tag.putDouble("Y", this.y);
         tag.putDouble("Z", this.z);
         return tag;
      }
   }
}
