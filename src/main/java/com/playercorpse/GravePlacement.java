package com.playercorpse;

import com.mojang.authlib.GameProfile;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds the block a decayed corpse turns into its grave at. The ground right under the corpse is
 * always preferred. If a flower, torch, crop or anything else already stands there, the closest
 * free spot around it is used instead. Under water the surface comes first. Spots the owner is not
 * allowed to open a block at are never used.
 */
public final class GravePlacement {
   private static final int MAX_DROP = 16;
   private static final int SEARCH_RADIUS = 4;
   private static final int FLOATING_RADIUS = 2;
   private static final int SEARCH_HEIGHT = 3;
   /** Closest first, and rather to the side than up or down. */
   private static final List<BlockPos> OFFSETS = BlockPos.betweenClosedStream(
         -SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS
      )
      .map(BlockPos::immutable)
      .sorted(Comparator.comparingInt(pos -> pos.getX() * pos.getX() + pos.getZ() * pos.getZ() + 2 * pos.getY() * pos.getY()))
      .toList();
   private static final Predicate<BlockState> BARE = state -> state.isAir() || state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1;
   /** Grass, ferns and the like. Only used where they cover everything around the corpse. */
   private static final Predicate<BlockState> OVERGROWN = state -> state.canBeReplaced() && state.getFluidState().isEmpty();
   private static final Predicate<BlockState> LIQUID = state -> state.getBlock() instanceof LiquidBlock;

   private GravePlacement() {
   }

   /** Returns null if there is no room at all. The corpse then has to stay where it is. */
   @Nullable
   public static BlockPos find(ServerLevel level, BlockPos corpsePos, @Nullable UUID owner) {
      BlockPos surface = surfaceAbove(level, corpsePos);
      if (surface != null) {
         BlockPos atSurface = firstFree(level, surface, owner);
         if (atSurface != null) {
            return atSurface;
         }
      }

      BlockPos dry = firstFree(level, corpsePos, owner);
      return dry != null ? dry : search(level, corpsePos, owner, FLOATING_RADIUS, false, LIQUID);
   }

   @Nullable
   private static BlockPos firstFree(ServerLevel level, BlockPos start, @Nullable UUID owner) {
      BlockPos ground = groundBelow(level, start);
      BlockPos center = ground != null ? ground : start;
      BlockPos found = search(level, center, owner, SEARCH_RADIUS, true, BARE);
      if (found == null) {
         found = search(level, center, owner, SEARCH_RADIUS, true, OVERGROWN);
      }

      // Above deep water, lava or a hole a floating grave can still be reached.
      return found != null ? found : search(level, start, owner, FLOATING_RADIUS, false, BARE);
   }

   /** The first block above the water or lava the corpse lies in. Null if it lies dry, or in a flooded cave with rock above. */
   @Nullable
   private static BlockPos surfaceAbove(ServerLevel level, BlockPos start) {
      BlockPos.MutableBlockPos pos = start.mutable();
      while (!level.getFluidState(pos).isEmpty()) {
         pos.move(0, 1, 0);
      }

      BlockState top = level.getBlockState(pos);
      boolean open = top.is(BlockTags.ICE) || !top.isCollisionShapeFullBlock(level, pos);
      return open && pos.getY() > start.getY() ? pos.immutable() : null;
   }

   @Nullable
   private static BlockPos groundBelow(ServerLevel level, BlockPos start) {
      BlockPos.MutableBlockPos pos = start.mutable();
      for (int i = 0; i < MAX_DROP; i++) {
         if (isSolid(level, pos)) {
            return pos.above();
         }

         if (!level.getFluidState(pos).isEmpty()) {
            return null;
         }

         pos.move(0, -1, 0);
      }

      return null;
   }

   @Nullable
   private static BlockPos search(
      ServerLevel level, BlockPos center, @Nullable UUID owner, int radius, boolean onGround, Predicate<BlockState> free
   ) {
      for (BlockPos offset : OFFSETS) {
         if (Math.abs(offset.getX()) <= radius && Math.abs(offset.getZ()) <= radius) {
            BlockPos pos = center.offset(offset);
            if (!level.isOutsideBuildHeight(pos)
               && level.hasChunkAt(pos)
               && free.test(level.getBlockState(pos))
               && level.getBlockEntity(pos) == null
               && (!onGround || isSolid(level, pos.below()))
               && isReachable(level, pos, owner)) {
               return pos;
            }
         }
      }

      return null;
   }

   private static boolean isSolid(ServerLevel level, BlockPos pos) {
      return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
   }

   /** Same rule as vanilla's spawn protection. Asked by id, because the owner does not have to be online. */
   private static boolean isReachable(ServerLevel level, BlockPos pos, @Nullable UUID owner) {
      if (!level.getWorldBorder().isWithinBounds(pos)) {
         return false;
      }

      if (!level.getServer().isDedicatedServer() || level.dimension() != Level.OVERWORLD) {
         return true;
      }

      PlayerList players = level.getServer().getPlayerList();
      BlockPos spawn = level.getSharedSpawnPos();
      int distance = Math.max(Math.abs(pos.getX() - spawn.getX()), Math.abs(pos.getZ() - spawn.getZ()));
      return distance > level.getServer().getSpawnProtectionRadius()
         || level.getServer().getSpawnProtectionRadius() <= 0
         || players.getOps().isEmpty()
         || owner != null && players.isOp(new GameProfile(owner, ""));
   }
}
