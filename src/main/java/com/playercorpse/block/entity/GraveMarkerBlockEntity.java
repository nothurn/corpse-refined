package com.playercorpse.block.entity;

import com.google.gson.JsonParseException;
import com.playercorpse.PlayerCorpseConfig;
import com.playercorpse.PlayerCorpseNetworking;
import com.playercorpse.SavedItems;
import com.playercorpse.block.GraveMarkerBlock;
import com.playercorpse.entity.PlayerCorpseEntity;
import com.playercorpse.menu.PlayerCorpseMenu;
import com.playercorpse.registry.PlayerCorpseBlockEntities;
import com.playercorpse.registry.PlayerCorpseBlocks;
import com.playercorpse.registry.PlayerCorpseMenus;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.StringUtil;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class GraveMarkerBlockEntity extends BlockEntity implements MenuProvider {
   public static final int LINES = 4;
   public static final int MAX_FLOWERS = 3;
   private static final int MAX_LINE_LENGTH = 64;
   private final SimpleContainer inventory = this.createBoundContainer(PlayerCorpseEntity.CONTAINER_SIZE);
   private final SimpleContainer equipment = this.createBoundContainer(PlayerCorpseEntity.EQUIPMENT_SIZE);
   private final int[] generalOriginalSlots = new int[PlayerCorpseEntity.CONTAINER_SIZE];
   @Nullable
   private UUID ownerUuid;
   private String ownerName = "";
   private String deathCauseText = "";
   private long deathEpochSec = 0L;
   private final Component[] inscription = new Component[LINES];
   private final List<ItemStack> flowers = new ArrayList<>();
   @Nullable
   private UUID buriedBy;
   /** Who has the window for the inscription open right now. */
   @Nullable
   private UUID writer;
   private long dugAt = Long.MIN_VALUE / 2;

   public GraveMarkerBlockEntity(BlockPos pos, BlockState state) {
      super(PlayerCorpseBlockEntities.GRAVE_MARKER.get(), pos, state);
      Arrays.fill(this.generalOriginalSlots, -1);
      Arrays.fill(this.inscription, Component.empty());
      this.inventory.addListener(container -> this.setChanged());
      this.equipment.addListener(container -> this.setChanged());
   }

   private SimpleContainer createBoundContainer(int size) {
      return new SimpleContainer(size) {
         @Override
         public boolean stillValid(Player player) {
            return GraveMarkerBlockEntity.this.level != null
               && !GraveMarkerBlockEntity.this.isRemoved()
               && GraveMarkerBlockEntity.this.level.getBlockEntity(GraveMarkerBlockEntity.this.worldPosition) == GraveMarkerBlockEntity.this
               && GraveMarkerBlockEntity.this.level.getBlockState(GraveMarkerBlockEntity.this.worldPosition).is(PlayerCorpseBlocks.GRAVE_MARKER.get())
               && player.distanceToSqr(
                  GraveMarkerBlockEntity.this.worldPosition.getX() + 0.5,
                  GraveMarkerBlockEntity.this.worldPosition.getY() + 0.5,
                  GraveMarkerBlockEntity.this.worldPosition.getZ() + 0.5
               ) <= 64.0;
         }
      };
   }

   public void transferFrom(SimpleContainer sourceInventory, SimpleContainer sourceEquipment, int[] sourceOriginalSlots) {
      for (int i = 0; i < sourceInventory.getContainerSize(); i++) {
         this.inventory.setItem(i, sourceInventory.getItem(i));
      }

      for (int i = 0; i < sourceEquipment.getContainerSize(); i++) {
         this.equipment.setItem(i, sourceEquipment.getItem(i));
      }

      System.arraycopy(sourceOriginalSlots, 0, this.generalOriginalSlots, 0, Math.min(sourceOriginalSlots.length, this.generalOriginalSlots.length));
      sourceInventory.clearContent();
      sourceEquipment.clearContent();
      this.setChanged();
   }

   public void copyOwnerAndDeathMetadata(@Nullable UUID ownerUuid, String ownerName, String deathCauseText, long deathEpochSec) {
      this.ownerUuid = ownerUuid;
      this.ownerName = ownerName != null ? ownerName : "";
      this.deathCauseText = deathCauseText != null ? deathCauseText : "";
      this.deathEpochSec = Math.max(0L, deathEpochSec);
      this.setChanged();
   }

   public long getRemainingOwnerLockSeconds(ServerPlayer player) {
      if (player.getUUID().equals(this.ownerUuid) || player.hasPermissions(2)) {
         return 0L;
      }
      return this.getRemainingLockSeconds();
   }

   /** How long the grave still belongs to its owner alone, no matter who asks. */
   public long getRemainingLockSeconds() {
      long lockSec = PlayerCorpseConfig.OWNER_ONLY_LOOT_SECONDS.get();
      if (lockSec <= 0L || this.ownerUuid == null || this.deathEpochSec <= 0L) {
         return 0L;
      }
      long elapsed = Math.max(0L, (System.currentTimeMillis() / 1000L) - this.deathEpochSec);
      return Math.max(0L, lockSec - elapsed);
   }

   public static boolean isFlower(ItemStack stack) {
      return stack.is(ItemTags.SMALL_FLOWERS) || stack.is(ItemTags.TALL_FLOWERS);
   }

   public boolean hasRoomForFlower() {
      return this.flowers.size() < MAX_FLOWERS;
   }

   public void layFlower(ItemStack flower) {
      this.flowers.add(flower);
      this.showChanges();
   }

   public List<ItemStack> getFlowers() {
      return this.flowers;
   }

   public Component getInscription(int line) {
      return this.inscription[line];
   }

   /** Called once for a new grave, before anyone can write on it. */
   public void dug(@Nullable ServerPlayer digger, Component... lines) {
      if (digger != null) {
         this.buriedBy = digger.getUUID();
         this.dugAt = digger.level().getGameTime();
      }

      for (int i = 0; i < LINES; i++) {
         this.inscription[i] = i < lines.length ? lines[i] : Component.empty();
      }

      this.showChanges();
   }

   public long ticksSinceDug() {
      return this.level != null ? this.level.getGameTime() - this.dugAt : Long.MAX_VALUE;
   }

   private boolean mayWrite(ServerPlayer player) {
      return this.ownerUuid == null || player.getUUID().equals(this.ownerUuid) || player.getUUID().equals(this.buriedBy) || player.hasPermissions(2);
   }

   public void openInscription(ServerPlayer player) {
      if (this.getBlockState().getValue(GraveMarkerBlock.STYLE).hasInscription() && player.mayBuild() && this.mayWrite(player) && PlayerCorpseNetworking.canWrite(player)) {
         this.writer = player.getUUID();
         // A new grave would otherwise reach the client only after the window
         player.connection.send(new ClientboundBlockUpdatePacket(this.worldPosition, this.getBlockState()));
         player.connection.send(this.getUpdatePacket());
         PlayerCorpseNetworking.openInscription(player, this.worldPosition);
      }
   }

   /** Only from the player the window was opened for. A line that was not touched stays as it is, so it keeps its translation. */
   public void write(ServerPlayer player, List<Optional<String>> lines) {
      if (player.getUUID().equals(this.writer) && player.distanceToSqr(this.worldPosition.getCenter()) <= 64.0 && player.mayBuild() && player.serverLevel().mayInteract(player, this.worldPosition)) {
         this.writer = null;

         for (int i = 0; i < Math.min(LINES, lines.size()); i++) {
            if (lines.get(i).isPresent()) {
               String text = StringUtil.filterText(lines.get(i).get());
               this.inscription[i] = Component.literal(text.substring(0, Math.min(MAX_LINE_LENGTH, text.length())));
            }
         }

         this.showChanges();
      }
   }

   private void showChanges() {
      this.setChanged();
      if (this.level != null && !this.level.isClientSide()) {
         this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
      }
   }

   /** Only what can be seen from outside. What lies in the grave is nobody's business. */
   @Override
   public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
      CompoundTag tag = new CompoundTag();
      this.saveOutside(tag, registries);
      return tag;
   }

   @Override
   public Packet<ClientGamePacketListener> getUpdatePacket() {
      return ClientboundBlockEntityDataPacket.create(this);
   }

   private void saveOutside(CompoundTag tag, HolderLookup.Provider registries) {
      if (Arrays.stream(this.inscription).anyMatch(line -> !line.getString().isEmpty())) {
         ListTag lines = new ListTag();
         for (Component line : this.inscription) {
            lines.add(StringTag.valueOf(Component.Serializer.toJson(line, registries)));
         }

         tag.put("Inscription", lines);
      }

      if (!this.flowers.isEmpty()) {
         ListTag list = new ListTag();
         for (ItemStack flower : this.flowers) {
            list.add(flower.save(registries));
         }

         tag.put("Flowers", list);
      }
   }

   private void loadOutside(CompoundTag tag, HolderLookup.Provider registries) {
      ListTag lines = tag.getList("Inscription", Tag.TAG_STRING);
      for (int i = 0; i < LINES; i++) {
         Component line = null;
         try {
            line = i < lines.size() ? Component.Serializer.fromJson(lines.getString(i), registries) : null;
         } catch (JsonParseException e) {
            // A damaged line is not worth losing the grave for
         }

         this.inscription[i] = line != null ? line : Component.empty();
      }

      this.flowers.clear();
      for (Tag flower : tag.getList("Flowers", Tag.TAG_COMPOUND)) {
         ItemStack.parse(registries, flower).ifPresent(this.flowers::add);
      }
   }

   public int quickRestoreFor(ServerPlayer serverPlayer) {
      int restored = PlayerCorpseNetworking.quickRestoreAll(serverPlayer, this.equipment, this.inventory, this.generalOriginalSlots);
      this.setChanged();
      return restored;
   }

   public int remainingItemCount() {
      return PlayerCorpseNetworking.countNonEmptyStacks(this.equipment) + PlayerCorpseNetworking.countNonEmptyStacks(this.inventory);
   }

   public String formatDeathInfoSummary() {
      return PlayerCorpseEntity.formatDeathSummary(this.ownerName, this.deathCauseText, this.deathEpochSec);
   }

   public void dropContents() {
      if (this.level != null && !this.level.isClientSide()) {
         Containers.dropContents(this.level, this.worldPosition, this.inventory);
         Containers.dropContents(this.level, this.worldPosition, this.equipment);
         this.flowers.forEach(flower -> Containers.dropItemStack(this.level, this.worldPosition.getX(), this.worldPosition.getY(), this.worldPosition.getZ(), flower));
         this.flowers.clear();
         this.inventory.clearContent();
         this.equipment.clearContent();
         this.setChanged();
      }
   }

   @Override
   public Component getDisplayName() {
      if (this.ownerName != null && !this.ownerName.isBlank()) {
         return Component.translatable("playercorpse.grave.of", this.ownerName);
      }
      return Component.translatable("playercorpse.grave");
   }

   @Override
   public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
      return new PlayerCorpseMenu(
         PlayerCorpseMenus.CORPSE_MENU.get(), containerId, playerInventory, this.equipment, this.inventory, this.generalOriginalSlots
      );
   }

   @Override
   protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
      super.saveAdditional(tag, registries);
      SavedItems.save(tag, this.inventory, this.generalOriginalSlots, this.equipment, registries);
      this.saveOutside(tag, registries);
      if (this.buriedBy != null) {
         tag.putUUID("BuriedBy", this.buriedBy);
      }
      if (this.ownerUuid != null) {
         tag.putUUID("OwnerUUID", this.ownerUuid);
      }
      if (!this.ownerName.isEmpty()) {
         tag.putString("OwnerName", this.ownerName);
      }
      if (!this.deathCauseText.isEmpty()) {
         tag.putString("DeathCauseText", this.deathCauseText);
      }
      if (this.deathEpochSec > 0L) {
         tag.putLong("DeathEpochSec", this.deathEpochSec);
      }
   }

   @Override
   protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
      super.loadAdditional(tag, registries);
      SavedItems.load(tag, this.inventory, this.generalOriginalSlots, this.equipment, registries);
      this.loadOutside(tag, registries);
      this.buriedBy = tag.hasUUID("BuriedBy") ? tag.getUUID("BuriedBy") : null;
      this.ownerUuid = tag.hasUUID("OwnerUUID") ? tag.getUUID("OwnerUUID") : null;
      this.ownerName = tag.getString("OwnerName");
      this.deathCauseText = tag.getString("DeathCauseText");
      this.deathEpochSec = tag.getLong("DeathEpochSec");
   }
}
