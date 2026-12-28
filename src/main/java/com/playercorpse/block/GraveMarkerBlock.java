package com.playercorpse.block;

import com.mojang.serialization.MapCodec;
import com.playercorpse.PlayerCorpseConfig;
import com.playercorpse.PlayerCorpseNetworking;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class GraveMarkerBlock extends BaseEntityBlock {
   private static final float PROTECTED_RESISTANCE = 3600000.0F;
   public static final MapCodec<GraveMarkerBlock> CODEC = simpleCodec(GraveMarkerBlock::new);
   public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
   public static final EnumProperty<GraveStyle> STYLE = EnumProperty.create("style", GraveStyle.class);
   public static final EnumProperty<GraveMound> MOUND = EnumProperty.create("mound", GraveMound.class);
   /** After digging, the use key is usually still down. Those clicks must not open the new grave at once. */
   private static final long JUST_DUG_TICKS = 15L;
   private static final VoxelShape CROSS_SHAPE = Shapes.or(
      box(7.0, 0.0, 7.0, 9.0, 16.0, 9.0),
      box(3.0, 10.0, 7.0, 13.0, 12.0, 9.0)
   );
   private static final Map<Direction, VoxelShape> STONE_SHAPES = facing(new double[][]{{2, 0, 12, 14, 11, 15}, {4, 11, 12, 12, 13, 15}, {1, 0, 1, 15, 2, 12}, {3, 2, 2, 13, 3, 11}});
   private static final Map<Direction, VoxelShape> PET_SHAPES = facing(new double[][]{{3, 0, 12, 13, 8, 14}, {5, 8, 12, 11, 9.5, 14}, {3, 0, 3, 13, 1.5, 12}, {5, 1.5, 4, 11, 2.5, 11}});

   public GraveMarkerBlock(BlockBehaviour.Properties properties) {
      super(properties);
      this.registerDefaultState(
         this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(STYLE, GraveStyle.CROSS).setValue(MOUND, GraveMound.NONE)
      );
   }

   /** Boxes in pixels for a grave whose inscription looks north, turned into all four directions. */
   private static Map<Direction, VoxelShape> facing(double[][] boxes) {
      Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
      Direction direction = Direction.NORTH;
      for (int turn = 0; turn < 4; turn++) {
         VoxelShape shape = Shapes.empty();
         for (int i = 0; i < boxes.length; i++) {
            double[] b = boxes[i];
            shape = Shapes.or(shape, box(b[0], b[1], b[2], b[3], b[4], b[5]));
            boxes[i] = new double[]{16.0 - b[5], b[1], b[0], 16.0 - b[2], b[4], b[3]};
         }

         shapes.put(direction, shape);
         direction = direction.getClockWise();
      }

      return shapes;
   }

   @Override
   protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
      builder.add(FACING, STYLE, MOUND);
   }

   @Override
   protected BlockState rotate(BlockState state, Rotation rotation) {
      return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
   }

   @Override
   protected BlockState mirror(BlockState state, Mirror mirror) {
      return state.rotate(mirror.getRotation(state.getValue(FACING)));
   }

   @Override
   public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
      return state.getValue(STYLE) == GraveStyle.CROSS ? super.getSoundType(state, level, pos, entity) : SoundType.STONE;
   }

   @Override
   protected MapCodec<? extends BaseEntityBlock> codec() {
      return CODEC;
   }

   @Override
   protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return switch (state.getValue(STYLE)) {
         case CROSS -> CROSS_SHAPE;
         case STONE -> STONE_SHAPES.get(state.getValue(FACING));
         case PET -> PET_SHAPES.get(state.getValue(FACING));
      };
   }

   @Override
   protected RenderShape getRenderShape(BlockState state) {
      return RenderShape.MODEL;
   }

   @Override
   protected ItemInteractionResult useItemOn(
      ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult
   ) {
      if (GraveMarkerBlockEntity.isFlower(stack) && player.mayBuild() && level.getBlockEntity(pos) instanceof GraveMarkerBlockEntity grave && grave.hasRoomForFlower()) {
         if (!level.isClientSide()) {
            grave.layFlower(stack.consumeAndReturn(1, player));
            level.playSound(null, pos, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.8F, 1.1F);
         }

         return ItemInteractionResult.sidedSuccess(level.isClientSide());
      }

      return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
   }

   @Override
   protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
      if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof GraveMarkerBlockEntity grave) {
         if (grave.ticksSinceDug() < JUST_DUG_TICKS) {
            return InteractionResult.sidedSuccess(false);
         }

         long lockedSeconds = grave.getRemainingOwnerLockSeconds(serverPlayer);
         if (lockedSeconds > 0L) {
            serverPlayer.displayClientMessage(
               protectedMessage(lockedSeconds),
               true
            );
            return InteractionResult.sidedSuccess(false);
         }
         if (serverPlayer.isShiftKeyDown() && PlayerCorpseConfig.QUICK_RESTORE_ON_SNEAK.get()) {
            int restored = grave.quickRestoreFor(serverPlayer);
            int remaining = grave.remainingItemCount();
            if (restored > 0) {
               level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7F, 1.0F);
               String summary = remaining == 0
                  ? "Restored " + restored + " stack(s) from grave."
                  : "Restored " + restored + " stack(s) (" + remaining + " left in grave).";
               serverPlayer.displayClientMessage(Component.literal(summary).withStyle(ChatFormatting.GREEN), true);
            } else if (remaining == 0) {
               serverPlayer.displayClientMessage(Component.literal("Grave is empty.").withStyle(ChatFormatting.GRAY), true);
            } else {
               serverPlayer.displayClientMessage(Component.literal("Inventory full (" + remaining + " stack(s) left in grave).").withStyle(ChatFormatting.YELLOW), true);
            }
            return InteractionResult.sidedSuccess(false);
         }
         if (state.getValue(STYLE).hasInscription() && grave.remainingItemCount() == 0) {
            grave.openInscription(serverPlayer);
            return InteractionResult.sidedSuccess(false);
         }
         String info = grave.formatDeathInfoSummary();
         if (!info.isEmpty()) {
            serverPlayer.displayClientMessage(Component.literal(info).withStyle(ChatFormatting.GRAY), true);
         }
         serverPlayer.openMenu(grave);
      }

      return InteractionResult.sidedSuccess(level.isClientSide());
   }

   @Override
   protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof GraveMarkerBlockEntity grave) {
         grave.dropContents();
      }

      super.onRemove(state, level, pos, newState, isMoving);
   }

   public static Component protectedMessage(long lockedSeconds) {
      return Component.literal("Grave is protected for its owner (" + lockedSeconds + "s left).").withStyle(ChatFormatting.RED);
   }

   /** Explosions would throw the items on the ground for everyone while the grave still belongs to its owner alone. */
   @Override
   public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
      return isLocked(level, pos) ? PROTECTED_RESISTANCE : super.getExplosionResistance(state, level, pos, explosion);
   }

   @Override
   public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
      return !isLocked(level, pos) && super.canEntityDestroy(state, level, pos, entity);
   }

   private static boolean isLocked(BlockGetter level, BlockPos pos) {
      return level.getBlockEntity(pos) instanceof GraveMarkerBlockEntity grave && grave.getRemainingLockSeconds() > 0L;
   }

   @Nullable
   @Override
   public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return new GraveMarkerBlockEntity(pos, state);
   }
}
