package com.playercorpse.block;

import net.minecraft.util.StringRepresentable;

/** CROSS is what a decayed corpse leaves behind and what every older grave is. The other two are dug and carry an inscription. */
public enum GraveStyle implements StringRepresentable {
   CROSS("cross"),
   STONE("stone"),
   PET("pet");

   private final String name;

   GraveStyle(String name) {
      this.name = name;
   }

   @Override
   public String getSerializedName() {
      return this.name;
   }

   public boolean hasInscription() {
      return this != CROSS;
   }
}
