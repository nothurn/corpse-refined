package com.playercorpse;

import net.minecraft.util.Mth;

/**
 * How far a body has been buried. While the use key is held the game clicks every four ticks; as long as those clicks keep
 * coming the hole gets deeper, and when they stop it fills up again. Server and clients count the same clicks, so every
 * client can sink the body smoothly without being told the depth.
 */
public final class Digging {
   /** Three seconds. */
   public static final int NEEDED = 60;
   /** So many ticks may pass between two clicks. */
   private static final int PAUSE = 8;
   private int done;
   private int before;
   private int clicks;
   private int sinceClick = 1000;

   public void click() {
      this.clicks = this.sinceClick > PAUSE ? 1 : this.clicks + 1;
      this.sinceClick = 0;
   }

   public void tick() {
      this.before = this.done;
      this.sinceClick = Math.min(this.sinceClick + 1, 1000);
      this.done = this.clicks > 1 && this.sinceClick <= PAUSE ? Math.min(NEEDED, this.done + 1) : Math.max(0, this.done - 3);
   }

   /** One click that nothing followed. */
   public boolean wasSingleClick() {
      return this.clicks == 1 && this.sinceClick == PAUSE + 1;
   }

   public boolean isFinished() {
      return this.done >= NEEDED;
   }

   public void reset() {
      this.done = 0;
      this.before = 0;
      this.clicks = 0;
      this.sinceClick = 1000;
   }

   public float depth(float partialTick) {
      return Mth.lerp(partialTick, this.before, this.done) / NEEDED;
   }
}
