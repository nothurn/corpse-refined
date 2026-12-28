package com.playercorpse;

import com.playercorpse.PlayerCorpseTrackerData.Place;
import com.playercorpse.PlayerCorpseTrackerData.TrackedCorpse;
import com.playercorpse.entity.PlayerCorpseEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent.Post;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "playercorpse")
public final class PlayerCorpseCorpseTracker {
   private static final long CHECK_INTERVAL_TICKS = 20L;

   private PlayerCorpseCorpseTracker() {
   }

   public static void setActiveCorpse(ServerPlayer player, ServerLevel level, PlayerCorpseEntity corpse) {
      if (corpse.isInventoryEmpty()) {
         // Nothing to get back there. An arrow to an earlier corpse that still holds items is worth more.
         return;
      }

      PlayerCorpseTrackerData.get(level.getServer()).put(player.getUUID(), track(level, corpse));
      sendArrow(player, track(level, corpse));
   }

   /** The corpse was opened, or it is gone for good (removed or turned into a grave). */
   public static void stopTracking(ServerLevel level, PlayerCorpseEntity corpse) {
      corpse.getOwnerUuid().ifPresent(owner -> {
         TrackedCorpse tracked = PlayerCorpseTrackerData.get(level.getServer()).get(owner);
         if (tracked != null && tracked.corpse().equals(corpse.getUUID())) {
            clear(level.getServer(), owner, tracked);
         }
      });
   }

   /** Something took the corpse away. In another dimension the arrow leads to it there, and here still to where the player died. */
   static void carried(MinecraftServer server, UUID owner, TrackedCorpse tracked, ServerLevel level, PlayerCorpseEntity corpse) {
      TrackedCorpse now = level.dimension().equals(tracked.dimension())
         ? track(level, corpse)
         : new TrackedCorpse(
            tracked.dimension(), tracked.corpse(), tracked.x(), tracked.y(), tracked.z(), new Place(level.dimension(), corpse.getX(), corpse.getY(), corpse.getZ())
         );
      PlayerCorpseTrackerData.get(server).put(owner, now);
   }

   public static void carriedOff(ServerLevel level, PlayerCorpseEntity corpse) {
      corpse.getOwnerUuid().ifPresent(owner -> {
         TrackedCorpse tracked = PlayerCorpseTrackerData.get(level.getServer()).get(owner);
         if (tracked != null && tracked.corpse().equals(corpse.getUUID())) {
            carried(level.getServer(), owner, tracked, level, corpse);
         }
      });
   }

   public static boolean isTracking(MinecraftServer server, UUID owner) {
      return PlayerCorpseTrackerData.get(server).get(owner) != null;
   }

   @SubscribeEvent
   public static void onLevelTick(Post event) {
      if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % CHECK_INTERVAL_TICKS == 0L) {
         for (ServerPlayer player : level.players()) {
            update(level.getServer(), player);
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerLoggedIn(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         TrackedCorpse tracked = PlayerCorpseTrackerData.get(player.getServer()).get(player.getUUID());
         if (tracked != null) {
            sendArrow(player, tracked);
         }
      }
   }

   private static void update(MinecraftServer server, ServerPlayer player) {
      UUID owner = player.getUUID();
      TrackedCorpse tracked = PlayerCorpseTrackerData.get(server).get(owner);
      if (tracked == null) {
         return;
      }

      Place carried = tracked.carried();
      ServerLevel level = server.getLevel(carried == null ? tracked.dimension() : carried.dimension());
      if (level == null) {
         return;
      }

      Entity entity = level.getEntity(tracked.corpse());
      if (entity instanceof PlayerCorpseEntity corpse && !corpse.isInventoryEmpty() && !corpse.hasBeenOpened()) {
         carried(server, owner, tracked, level, corpse);
         sendArrow(player, PlayerCorpseTrackerData.get(server).get(owner));
      } else if (entity != null
         || isLoaded(level, carried == null ? BlockPos.containing(tracked.x(), tracked.y(), tracked.z()) : BlockPos.containing(carried.x(), carried.y(), carried.z()))) {
         clear(server, owner, tracked);
      } else if (carried != null) {
         // It depends on where the player is
         sendArrow(player, tracked);
      }
   }

   /** Without this check a corpse in an unloaded chunk would look like a missing one. */
   private static boolean isLoaded(ServerLevel level, BlockPos pos) {
      return level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos));
   }

   private static TrackedCorpse track(ServerLevel level, PlayerCorpseEntity corpse) {
      return new TrackedCorpse(level.dimension(), corpse.getUUID(), corpse.getX(), corpse.getY(), corpse.getZ(), null);
   }

   private static void clear(MinecraftServer server, UUID owner, TrackedCorpse tracked) {
      PlayerCorpseTrackerData.get(server).remove(owner);
      ServerPlayer player = server.getPlayerList().getPlayer(owner);
      if (player != null) {
         send(player, false, tracked);
      }
   }

   private static void sendArrow(ServerPlayer player, TrackedCorpse tracked) {
      send(player, true, tracked);
   }

   private static void send(ServerPlayer player, boolean active, TrackedCorpse tracked) {
      Place carried = tracked.carried();
      Place place = carried != null && carried.dimension().equals(player.level().dimension())
         ? carried
         : new Place(tracked.dimension(), tracked.x(), tracked.y(), tracked.z());
      PacketDistributor.sendToPlayer(
         player,
         new PlayerCorpseNetworking.CorpseTrackerSyncPayload(active, place.dimension().location().toString(), place.x(), place.y(), place.z()),
         new CustomPacketPayload[0]
      );
   }
}
