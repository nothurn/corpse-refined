package com.playercorpse.client;

import com.playercorpse.Burial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Only ever asked on the client, so a dedicated server never loads this class. */
public final class LocalHands {
   private LocalHands() {
   }

   /** Not while the attack key is down: whoever mines with a shovel means the block behind the corpse. */
   public static boolean wantToDig() {
      Minecraft minecraft = Minecraft.getInstance();
      LocalPlayer player = minecraft.player;
      return player != null && !minecraft.options.keyAttack.isDown() && Burial.holdsShovel(player, player.getMainHandItem());
   }
}
