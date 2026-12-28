package com.playercorpse;

import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.client.PlayerCorpseClientEvents;
import com.playercorpse.client.PlayerCorpseHudArrow;
import com.playercorpse.entity.PlayerCorpseEntity;
import com.playercorpse.history.DeathHistoryEntry;
import com.playercorpse.history.PlayerCorpseDeathHistoryData;
import com.playercorpse.menu.PlayerCorpseMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class PlayerCorpseNetworking {
   private PlayerCorpseNetworking() {
   }

   public static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
      PayloadRegistrar registrar = event.registrar("2");
      registrar.playToServer(
         PlayerCorpseNetworking.TransferItemsPayload.TYPE,
         PlayerCorpseNetworking.TransferItemsPayload.STREAM_CODEC,
         PlayerCorpseNetworking::handleTransferItems
      );
      registrar.playToServer(
         PlayerCorpseNetworking.RequestDeathHistoryPayload.TYPE,
         PlayerCorpseNetworking.RequestDeathHistoryPayload.STREAM_CODEC,
         PlayerCorpseNetworking::handleRequestDeathHistory
      );
      registrar.playToClient(
         PlayerCorpseNetworking.DeathHistorySyncPayload.TYPE,
         PlayerCorpseNetworking.DeathHistorySyncPayload.STREAM_CODEC,
         (payload, context) -> PlayerCorpseClientEvents.handleDeathHistorySync(payload)
      );
      registrar.playToClient(
         PlayerCorpseNetworking.CorpseTrackerSyncPayload.TYPE,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload.STREAM_CODEC,
         (payload, context) -> PlayerCorpseHudArrow.handleCorpseTrackerSync(payload)
      );
      registrar.playToServer(
         PlayerCorpseNetworking.SetGraveMarkersEnabledPayload.TYPE,
         PlayerCorpseNetworking.SetGraveMarkersEnabledPayload.STREAM_CODEC,
         PlayerCorpseNetworking::handleSetGraveMarkersEnabled
      );
      registrar.playToClient(
         PlayerCorpseNetworking.GraveSettingsSyncPayload.TYPE,
         PlayerCorpseNetworking.GraveSettingsSyncPayload.STREAM_CODEC,
         (payload, context) -> PlayerCorpseClientEvents.handleGraveSettingsSync(payload)
      );
      registrar.playToClient(
         PlayerCorpseNetworking.OpenInscriptionPayload.TYPE,
         PlayerCorpseNetworking.OpenInscriptionPayload.STREAM_CODEC,
         (payload, context) -> PlayerCorpseClientEvents.handleOpenInscription(payload)
      );
      registrar.playToServer(
         PlayerCorpseNetworking.WriteInscriptionPayload.TYPE,
         PlayerCorpseNetworking.WriteInscriptionPayload.STREAM_CODEC,
         PlayerCorpseNetworking::handleWriteInscription
      );
      // Optional: clients with an older version can still join, they only do not see the body fall
      registrar.optional().playToClient(
         PlayerCorpseNetworking.CorpsePosePayload.TYPE,
         PlayerCorpseNetworking.CorpsePosePayload.STREAM_CODEC,
         (payload, context) -> PlayerCorpseClientEvents.handleCorpsePose(payload)
      );
   }

   /** False for the machines of other mods that pretend to be a player. */
   public static boolean canWrite(ServerPlayer player) {
      return player.connection.hasChannel(OpenInscriptionPayload.TYPE);
   }

   public static void openInscription(ServerPlayer player, BlockPos grave) {
      PacketDistributor.sendToPlayer(player, new OpenInscriptionPayload(grave), new CustomPacketPayload[0]);
   }

   private static void handleWriteInscription(PlayerCorpseNetworking.WriteInscriptionPayload payload, IPayloadContext context) {
      if (context.player() instanceof ServerPlayer player) {
         // Servers can have a filter for what players write, the same as for signs
         List<Optional<String>> lines = payload.lines();
         player.getTextFilter().processMessageBundle(lines.stream().map(line -> line.orElse("")).toList()).thenAcceptAsync(filtered -> {
            if (!player.hasDisconnected()
               && player.level().isLoaded(payload.grave())
               && player.level().getBlockEntity(payload.grave()) instanceof GraveMarkerBlockEntity grave) {
               grave.write(player, IntStream.range(0, lines.size()).mapToObj(i -> lines.get(i).map(line -> filtered.get(i).filteredOrEmpty())).toList());
            }
         }, player.server);
      }
   }

   public record OpenInscriptionPayload(BlockPos grave) implements CustomPacketPayload {
      public static final CustomPacketPayload.Type<OpenInscriptionPayload> TYPE = new CustomPacketPayload.Type<>(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "open_inscription")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, OpenInscriptionPayload> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC, OpenInscriptionPayload::grave, OpenInscriptionPayload::new
      );

      @Override
      public CustomPacketPayload.Type<OpenInscriptionPayload> type() {
         return TYPE;
      }
   }

   /** A line that was left alone is empty here, see GraveMarkerBlockEntity#write. */
   public record WriteInscriptionPayload(BlockPos grave, List<Optional<String>> lines) implements CustomPacketPayload {
      public static final CustomPacketPayload.Type<WriteInscriptionPayload> TYPE = new CustomPacketPayload.Type<>(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "write_inscription")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, WriteInscriptionPayload> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC, WriteInscriptionPayload::grave,
         ByteBufCodecs.optional(ByteBufCodecs.stringUtf8(256)).apply(ByteBufCodecs.list(GraveMarkerBlockEntity.LINES)).cast(), WriteInscriptionPayload::lines,
         WriteInscriptionPayload::new
      );

      @Override
      public CustomPacketPayload.Type<WriteInscriptionPayload> type() {
         return TYPE;
      }
   }

   public static void sendPose(ServerPlayer player, int entityId, int age, Fall pose) {
      if (player.connection.hasChannel(CorpsePosePayload.TYPE)) {
         PacketDistributor.sendToPlayer(player, new CorpsePosePayload(entityId, age, pose.save()), new CustomPacketPayload[0]);
      }
   }

   /** How the body falls and lies, sent once to everyone who comes to see it. */
   public record CorpsePosePayload(int entityId, int age, net.minecraft.nbt.CompoundTag pose) implements CustomPacketPayload {
      public static final CustomPacketPayload.Type<CorpsePosePayload> TYPE = new CustomPacketPayload.Type<>(
         net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("playercorpse", "corpse_pose")
      );
      public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, CorpsePosePayload> STREAM_CODEC =
         net.minecraft.network.codec.StreamCodec.composite(
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, CorpsePosePayload::entityId,
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, CorpsePosePayload::age,
            net.minecraft.network.codec.ByteBufCodecs.TRUSTED_COMPOUND_TAG, CorpsePosePayload::pose,
            CorpsePosePayload::new
         );

      @Override
      public CustomPacketPayload.Type<CorpsePosePayload> type() {
         return TYPE;
      }
   }

   private static void handleRequestDeathHistory(PlayerCorpseNetworking.RequestDeathHistoryPayload payload, IPayloadContext context) {
      if (context.player() instanceof ServerPlayer serverPlayer) {
         List var4 = PlayerCorpseDeathHistoryData.get(serverPlayer.serverLevel()).getEntries(serverPlayer.getUUID());
         PacketDistributor.sendToPlayer(
            serverPlayer,
            new PlayerCorpseNetworking.DeathHistorySyncPayload(
               var4, (Boolean)PlayerCorpseConfig.GRAVE_MARKERS_ENABLED.get(), canManageGraveMarkers(serverPlayer)
            ),
            new CustomPacketPayload[0]
         );
      }
   }

   private static void handleSetGraveMarkersEnabled(
      PlayerCorpseNetworking.SetGraveMarkersEnabledPayload payload, IPayloadContext context
   ) {
      if (context.player() instanceof ServerPlayer serverPlayer) {
         if (canManageGraveMarkers(serverPlayer)) {
            PlayerCorpseConfig.GRAVE_MARKERS_ENABLED.set(payload.enabled());
            PlayerCorpseConfig.SPEC.save();
         }

         PacketDistributor.sendToPlayer(
            serverPlayer,
            new PlayerCorpseNetworking.GraveSettingsSyncPayload(
               (Boolean)PlayerCorpseConfig.GRAVE_MARKERS_ENABLED.get(), canManageGraveMarkers(serverPlayer)
            ),
            new CustomPacketPayload[0]
         );
      }
   }

   private static boolean canManageGraveMarkers(ServerPlayer player) {
      return player.hasPermissions(2);
   }

   private static void handleTransferItems(PlayerCorpseNetworking.TransferItemsPayload payload, IPayloadContext context) {
      if (context.player() instanceof ServerPlayer serverPlayer) {
         if (serverPlayer.containerMenu instanceof PlayerCorpseMenu corpseMenu && corpseMenu.stillValid(serverPlayer)) {
            quickRestoreAll(serverPlayer, corpseMenu.getEquipmentContainer(), corpseMenu.getGeneralContainer(), corpseMenu.getGeneralOriginalSlots());
         }
      }
   }

   /**
    * Restores equipment into armor/offhand slots, restores general items into their original slots
    * when free, and places any remaining items into available inventory slots without ever deleting items.
    * Returns the number of stacks moved out of the corpse/grave.
    */
   public static int quickRestoreAll(
      ServerPlayer serverPlayer, Container equipmentContainer, Container generalContainer, int[] originalSlots
   ) {
      int before = countNonEmptyStacks(equipmentContainer) + countNonEmptyStacks(generalContainer);
      autoEquip(serverPlayer, equipmentContainer);
      restoreToOriginalSlots(serverPlayer, generalContainer, originalSlots);
      transferAllInto(serverPlayer, equipmentContainer);
      transferAllInto(serverPlayer, generalContainer);
      int after = countNonEmptyStacks(equipmentContainer) + countNonEmptyStacks(generalContainer);
      return Math.max(0, before - after);
   }

   public static int countNonEmptyStacks(Container container) {
      int count = 0;
      for (int i = 0; i < container.getContainerSize(); i++) {
         if (!container.getItem(i).isEmpty()) {
            count++;
         }
      }
      return count;
   }

   private static void autoEquip(ServerPlayer serverPlayer, Container equipmentContainer) {
      for (int i = 0; i < PlayerCorpseEntity.EQUIPMENT_SIZE; i++) {
         ItemStack stack = equipmentContainer.getItem(i);
         if (!stack.isEmpty()) {
            EquipmentSlot equipmentSlot = PlayerCorpseEntity.equipmentSlotAt(i);
            if (serverPlayer.getItemBySlot(equipmentSlot).isEmpty()) {
               serverPlayer.setItemSlot(equipmentSlot, stack);
               equipmentContainer.setItem(i, ItemStack.EMPTY);
            }
         }
      }

      equipmentContainer.setChanged();
   }

   /**
    * Bulk-transfer counterpart of PlayerCorpseMenu's single-click
    * quickMoveStack slot-preservation - tries each item's original
    * player-inventory slot first, same as the shift-click path, before the
    * generic transferAllInto() fallback below handles whatever's left.
    *
    * originalSlot < 36 guard (2026-08-11): serverPlayer.getInventory() is
    * the vanilla Inventory, whose getItem/setItem cover its FULL 41-slot
    * combined space (36 general + 4 armor + 1 offhand - confirmed against
    * the decompiled source), not just the 36-slot general range this
    * corpse's own general container occupies. Without this check, a stored
    * originalSlot of 36-40 (possible before the PlayerCorpseEvents fix that
    * now clamps it at the source - kept here too in case NBT-loaded data
    * from before that fix is still on disk) would write straight into the
    * player's live armor/offhand slot instead of their general inventory.
    */
   private static void restoreToOriginalSlots(ServerPlayer serverPlayer, Container generalContainer, int[] originalSlots) {
      if (originalSlots != null) {
         for (int corpseSlot = 0; corpseSlot < generalContainer.getContainerSize(); corpseSlot++) {
            ItemStack stack = generalContainer.getItem(corpseSlot);
            if (!stack.isEmpty()) {
               int originalSlot = originalSlots[corpseSlot];
               if (originalSlot >= 0 && originalSlot < 36 && serverPlayer.getInventory().getItem(originalSlot).isEmpty()) {
                  serverPlayer.getInventory().setItem(originalSlot, stack);
                  generalContainer.setItem(corpseSlot, ItemStack.EMPTY);
               }
            }
         }

         generalContainer.setChanged();
      }
   }

   private static void transferAllInto(ServerPlayer serverPlayer, Container container) {
      for (int slot = 0; slot < container.getContainerSize(); slot++) {
         ItemStack stack = container.getItem(slot);
         if (!stack.isEmpty()) {
            serverPlayer.getInventory().add(stack);
            if (stack.isEmpty()) {
               container.setItem(slot, ItemStack.EMPTY);
            }
         }
      }

      container.setChanged();
   }

   public record CorpseTrackerSyncPayload(boolean active, String dimensionId, double x, double y, double z) implements CustomPacketPayload {
      public static final Type<PlayerCorpseNetworking.CorpseTrackerSyncPayload> TYPE = new Type(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "corpse_tracker_sync")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCorpseNetworking.CorpseTrackerSyncPayload> STREAM_CODEC = StreamCodec.composite(
         ByteBufCodecs.BOOL,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload::active,
         ByteBufCodecs.STRING_UTF8,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload::dimensionId,
         ByteBufCodecs.DOUBLE,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload::x,
         ByteBufCodecs.DOUBLE,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload::y,
         ByteBufCodecs.DOUBLE,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload::z,
         PlayerCorpseNetworking.CorpseTrackerSyncPayload::new
      );

      public Type<PlayerCorpseNetworking.CorpseTrackerSyncPayload> type() {
         return TYPE;
      }
   }

   public record DeathHistorySyncPayload(
      List<DeathHistoryEntry> entries, boolean graveMarkersEnabled, boolean canManageGraveMarkers
   ) implements CustomPacketPayload {
      public static final Type<PlayerCorpseNetworking.DeathHistorySyncPayload> TYPE = new Type(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "death_history_sync")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCorpseNetworking.DeathHistorySyncPayload> STREAM_CODEC = StreamCodec.composite(
         ByteBufCodecs.collection(ArrayList::new, DeathHistoryEntry.STREAM_CODEC),
         PlayerCorpseNetworking.DeathHistorySyncPayload::entries,
         ByteBufCodecs.BOOL,
         PlayerCorpseNetworking.DeathHistorySyncPayload::graveMarkersEnabled,
         ByteBufCodecs.BOOL,
         PlayerCorpseNetworking.DeathHistorySyncPayload::canManageGraveMarkers,
         PlayerCorpseNetworking.DeathHistorySyncPayload::new
      );

      public Type<PlayerCorpseNetworking.DeathHistorySyncPayload> type() {
         return TYPE;
      }
   }

   public record RequestDeathHistoryPayload() implements CustomPacketPayload {
      public static final Type<PlayerCorpseNetworking.RequestDeathHistoryPayload> TYPE = new Type(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "request_death_history")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCorpseNetworking.RequestDeathHistoryPayload> STREAM_CODEC = StreamCodec.unit(
         new PlayerCorpseNetworking.RequestDeathHistoryPayload()
      );

      public Type<PlayerCorpseNetworking.RequestDeathHistoryPayload> type() {
         return TYPE;
      }
   }

   public record TransferItemsPayload() implements CustomPacketPayload {
      public static final Type<PlayerCorpseNetworking.TransferItemsPayload> TYPE = new Type(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "transfer_items")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCorpseNetworking.TransferItemsPayload> STREAM_CODEC = StreamCodec.unit(
         new PlayerCorpseNetworking.TransferItemsPayload()
      );

      public Type<PlayerCorpseNetworking.TransferItemsPayload> type() {
         return TYPE;
      }
   }

   public record SetGraveMarkersEnabledPayload(boolean enabled) implements CustomPacketPayload {
      public static final Type<PlayerCorpseNetworking.SetGraveMarkersEnabledPayload> TYPE = new Type(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "set_grave_markers_enabled")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCorpseNetworking.SetGraveMarkersEnabledPayload> STREAM_CODEC = StreamCodec.composite(
         ByteBufCodecs.BOOL,
         PlayerCorpseNetworking.SetGraveMarkersEnabledPayload::enabled,
         PlayerCorpseNetworking.SetGraveMarkersEnabledPayload::new
      );

      public Type<PlayerCorpseNetworking.SetGraveMarkersEnabledPayload> type() {
         return TYPE;
      }
   }

   public record GraveSettingsSyncPayload(boolean enabled, boolean canManage) implements CustomPacketPayload {
      public static final Type<PlayerCorpseNetworking.GraveSettingsSyncPayload> TYPE = new Type(
         ResourceLocation.fromNamespaceAndPath("playercorpse", "grave_settings_sync")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCorpseNetworking.GraveSettingsSyncPayload> STREAM_CODEC = StreamCodec.composite(
         ByteBufCodecs.BOOL,
         PlayerCorpseNetworking.GraveSettingsSyncPayload::enabled,
         ByteBufCodecs.BOOL,
         PlayerCorpseNetworking.GraveSettingsSyncPayload::canManage,
         PlayerCorpseNetworking.GraveSettingsSyncPayload::new
      );

      public Type<PlayerCorpseNetworking.GraveSettingsSyncPayload> type() {
         return TYPE;
      }
   }
}
