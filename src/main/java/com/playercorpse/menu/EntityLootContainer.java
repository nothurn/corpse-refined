package com.playercorpse.menu;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Loot container owned by a corpse (or a legacy grave entity). Unlike a plain
 * SimpleContainer, whose stillValid is always true, it is only usable while its
 * entity is still in the world, in the player's dimension and within reach.
 * Otherwise a window left open after the corpse was unloaded or removed would
 * keep handing out items that were already saved or dropped, and would swallow
 * items placed into it. Same 8-block limit as GraveMarkerBlockEntity.
 */
public final class EntityLootContainer extends SimpleContainer {
   private static final double MAX_DISTANCE_SQR = 64.0;
   private final Entity owner;

   public EntityLootContainer(Entity owner, int size) {
      super(size);
      this.owner = owner;
   }

   @Override
   public boolean stillValid(Player player) {
      return !this.owner.isRemoved()
         && player.level() == this.owner.level()
         && player.distanceToSqr(this.owner) <= MAX_DISTANCE_SQR;
   }
}
