package com.playercorpse.block;

import net.minecraft.tags.BlockTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What was heaped up over the body: the earth it lay on, or stones where nobody can dig. */
public enum GraveMound implements StringRepresentable {
   NONE("none"),
   DIRT("dirt"),
   SAND("sand"),
   RED_SAND("red_sand"),
   GRAVEL("gravel"),
   STONES("stones");

   private final String name;

   GraveMound(String name) {
      this.name = name;
   }

   @Override
   public String getSerializedName() {
      return this.name;
   }

   public static GraveMound on(BlockState ground) {
      if (ground.is(Blocks.RED_SAND)) {
         return RED_SAND;
      } else if (ground.is(BlockTags.SAND)) {
         return SAND;
      } else if (ground.is(Blocks.GRAVEL)) {
         return GRAVEL;
      }

      return ground.is(BlockTags.DIRT) || ground.is(BlockTags.MINEABLE_WITH_SHOVEL) ? DIRT : STONES;
   }
}
