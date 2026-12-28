package com.playercorpse;

import com.playercorpse.block.GraveMarkerBlock;
import com.playercorpse.block.GraveMound;
import com.playercorpse.block.GraveStyle;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.registry.PlayerCorpseBlocks;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** Digging a grave by hand, and everything that is the same for players and pets. */
public final class Burial {
   /** Entity event: someone dug once. Clients without this version ignore it. */
   public static final byte DIG_EVENT = 101;
   private static final int SHOVEL_WEAR = 3;
   /** The blocks around it are only told once it is clear that the grave stays. */
   private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

   private Burial() {
   }

   public static boolean isShovel(ItemStack stack) {
      return stack.is(ItemTags.SHOVELS) || stack.canPerformAction(ItemAbilities.SHOVEL_DIG);
   }

   /** Sneaking keeps its old meaning, and nobody digs where they may not build. */
   public static boolean wantsToDig(Player player, ItemStack held) {
      return isOn() && holdsShovel(player, held);
   }

   /** Clients are told, their own config file may say something else. */
   public static boolean isOn() {
      return PlayerCorpseConfig.HAND_BURIAL_ENABLED.get() && PlayerCorpseConfig.GRAVE_MARKERS_ENABLED.get();
   }

   public static boolean holdsShovel(Player player, ItemStack held) {
      return isShovel(held) && !player.isShiftKeyDown() && player.mayBuild();
   }

   /** The last click was a moment ago, and there may be something else in the hand by now. */
   public static boolean mayFinish(ServerPlayer player, Entity body) {
      return wantsToDig(player, player.getMainHandItem()) && player.canInteractWithEntity(body, 1.0);
   }

   /** One spadeful: the sound and the crumbs of the ground the body lies on. */
   public static void digOnce(ServerLevel level, Entity body) {
      level.broadcastEntityEvent(body, DIG_EVENT);
      BlockState ground = groundUnder(level, body);
      SoundType sound = ground.getSoundType(level, body.blockPosition().below(), body);
      level.playSound(null, body.getX(), body.getY(), body.getZ(), sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 3.0F, sound.getPitch() * 0.7F);
      AABB box = body.getBoundingBox();
      level.sendParticles(
         new BlockParticleOption(ParticleTypes.BLOCK, ground), body.getX(), box.minY + 0.1, body.getZ(), 8, box.getXsize() * 0.3, 0.05, box.getZsize() * 0.3, 0.05
      );
   }

   private static BlockState groundUnder(ServerLevel level, Entity body) {
      BlockState ground = level.getBlockState(BlockPos.containing(body.getX(), body.getBoundingBox().minY - 0.2, body.getZ()));
      return ground.isAir() || !ground.getFluidState().isEmpty() ? Blocks.DIRT.defaultBlockState() : ground;
   }

   /**
    * Puts the grave on the best spot around the body. {@code digger} is null if the grave comes about by itself.
    * Returns null if there is no room or the digger may not build there; the digger has been told by then.
    */
   @Nullable
   public static GraveMarkerBlockEntity makeGrave(ServerLevel level, BlockPos body, @Nullable UUID owner, GraveStyle style, @Nullable ServerPlayer digger) {
      BlockPos pos = GravePlacement.find(level, body, owner);
      if (pos == null) {
         tell(digger, "playercorpse.grave.no_room");
         return null;
      }

      BlockState before = level.getBlockState(pos);
      BlockState grave = PlayerCorpseBlocks.GRAVE_MARKER.get().defaultBlockState();
      if (style != GraveStyle.CROSS) {
         Direction facing = digger != null ? digger.getDirection().getOpposite() : Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
         grave = grave.setValue(GraveMarkerBlock.STYLE, style)
            .setValue(GraveMarkerBlock.FACING, facing)
            .setValue(GraveMarkerBlock.MOUND, GraveMound.on(level.getBlockState(pos.below())));
      }

      BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
      if (digger != null && !level.mayInteract(digger, pos) || !level.setBlock(pos, grave, digger != null ? QUIETLY : Block.UPDATE_ALL)) {
         tell(digger, "playercorpse.grave.not_here");
         return null;
      }

      if (digger != null && EventHooks.onBlockPlace(digger, snapshot, Direction.UP)) {
         // Someone's claim. Nothing has been put into the grave yet, so it can simply go again
         level.setBlock(pos, before, QUIETLY);
         tell(digger, "playercorpse.grave.not_here");
         return null;
      }

      if (digger != null) {
         level.markAndNotifyBlock(pos, level.getChunkAt(pos), before, grave, Block.UPDATE_ALL, Block.UPDATE_LIMIT);
      }

      return level.getBlockEntity(pos) instanceof GraveMarkerBlockEntity made ? made : null;
   }

   /** The last touch once everything lies in the grave. */
   public static void finish(ServerLevel level, GraveMarkerBlockEntity grave, ServerPlayer digger) {
      BlockPos pos = grave.getBlockPos();
      SoundType sound = level.getBlockState(pos.below()).getSoundType(level, pos.below(), digger);
      level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
      digger.getMainHandItem().hurtAndBreak(SHOVEL_WEAR, digger, EquipmentSlot.MAINHAND);
      grave.openInscription(digger);
   }

   private static void tell(@Nullable ServerPlayer player, String key) {
      if (player != null) {
         player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
      }
   }
}
