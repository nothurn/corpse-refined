package com.playercorpse.client.renderer;

import com.playercorpse.Fall;
import com.playercorpse.Ragdoll;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Puts the parts of a vanilla model where the points of a fallen body are. */
final class BodyShape {
   /** The feet of an upright vanilla model are this many of its pixels below its origin. */
   private static final float SOLE = 24.016F;
   private static final Matrix3f FROM_BODY = new Matrix3f().scaling(-1.0F, -1.0F, 1.0F);

   final Ragdoll.Part part;
   /** From the middle between the upper corners of the trunk, in blocks from where the entity is drawn. */
   final Vector3f top = new Vector3f(), low = new Vector3f();
   /** x to the right side of the body, y up, z to the back. */
   final Quaternionf turn;
   private final Vector3f headTo = new Vector3f(), leftTo = new Vector3f(), rightTo = new Vector3f(), footLeftTo = new Vector3f(), footRightTo = new Vector3f();
   float lowest;

   BodyShape(Fall.Body body, float partialTick, double fromX, double fromY, double fromZ) {
      this(body, partialTick, fromX, fromY, fromZ, false);
   }

   /** @param ended where the body comes to rest instead of where it is now */
   BodyShape(Fall.Body body, float partialTick, double fromX, double fromY, double fromZ, boolean ended) {
      this.part = body.part;
      Vector3f off = new Vector3f((float)(body.ox - fromX), (float)(body.oy - fromY), (float)(body.oz - fromZ));
      Vector3f[] p = new Vector3f[body.end.length / 3];
      this.lowest = Float.MAX_VALUE;
      for (int k = 0; k < p.length; k++) {
         p[k] = (ended ? new Vector3f(body.end[k * 3], body.end[k * 3 + 1], body.end[k * 3 + 2]) : body.point(k, partialTick, new Vector3f())).add(off);
         this.lowest = Math.min(this.lowest, p[k].y);
      }

      this.turn = Ragdoll.turn(p[0], p[1], p[2], p[3]);
      this.top.set(p[0]).add(p[1]).mul(0.5F);
      this.low.set(p[2]).add(p[3]).mul(0.5F);
      if (this.part != Ragdoll.Part.LOWER) {
         this.headTo.set(p[Ragdoll.HEAD]);
         this.leftTo.set(p[Ragdoll.HAND_L]);
         this.rightTo.set(p[Ragdoll.HAND_R]);
      }

      if (this.part != Ragdoll.Part.UPPER) {
         int foot = this.part == Ragdoll.Part.WHOLE ? Ragdoll.WHOLE_FOOT_L : Ragdoll.FOOT_L;
         this.footLeftTo.set(p[foot]);
         this.footRightTo.set(p[foot + 1]);
      }
   }

   /** A place on the trunk: pixels to the right, height above the soles of an upright body, pixels to the back. */
   Vector3f place(float right, float height, float back) {
      boolean upper = this.part != Ragdoll.Part.LOWER;
      Vector3f v = this.turn.transform(new Vector3f(right, height - (upper ? 22.0F : 13.4F), back).mul(Ragdoll.PX));
      return v.add(upper ? this.top : this.low);
   }

   private static void set(ModelPart part, Vector3f at, Quaternionf turn) {
      part.x = -at.x / Ragdoll.PX;
      part.y = SOLE - at.y / Ragdoll.PX;
      part.z = at.z / Ragdoll.PX;
      // A model looks at its own -z with y down and x to its left, so its pose is turned over on both sides
      Matrix3f m = new Matrix3f().rotation(turn);
      m.mulLocal(FROM_BODY).mul(FROM_BODY);
      // Read from the matrix: the version of JOML in 1.21.1 returns wrong angles from getEulerAnglesZYX
      part.xRot = (float)Math.atan2(m.m12, m.m22);
      part.yRot = (float)Math.asin(Math.max(-1.0F, Math.min(1.0F, -m.m02)));
      part.zRot = (float)Math.atan2(m.m01, m.m00);
   }

   private Quaternionf towards(Vector3f joint, Vector3f end, float rest) {
      Vector3f to = new Vector3f(end).sub(joint);
      if (to.lengthSquared() < 1.0E-8F) {
         return new Quaternionf(this.turn);
      }

      Vector3f from = this.turn.transform(new Vector3f(0.0F, rest, 0.0F));
      return new Quaternionf().rotationTo(from, to.normalize()).mul(this.turn);
   }

   private void limb(ModelPart part, float right, float height, Vector3f end, float rest) {
      Vector3f joint = this.place(right, height, 0.0F);
      set(part, joint, this.towards(joint, end, rest));
   }

   void apply(HumanoidModel<?> model, boolean slim) {
      set(model.body, this.place(0.0F, 24.0F, 0.0F), this.turn);
      if (this.part != Ragdoll.Part.LOWER) {
         this.limb(model.head, 0.0F, 24.0F, this.headTo, 1.0F);
         this.limb(model.rightArm, 5.0F, slim ? 21.5F : 22.0F, this.rightTo, -1.0F);
         this.limb(model.leftArm, -5.0F, slim ? 21.5F : 22.0F, this.leftTo, -1.0F);
      }

      if (this.part != Ragdoll.Part.UPPER) {
         this.limb(model.rightLeg, 1.9F, 12.0F, this.footRightTo, -1.0F);
         this.limb(model.leftLeg, -1.9F, 12.0F, this.footLeftTo, -1.0F);
      }

      boolean above = this.part != Ragdoll.Part.LOWER, below = this.part != Ragdoll.Part.UPPER;
      model.head.visible &= above;
      model.leftArm.visible &= above;
      model.rightArm.visible &= above;
      model.leftLeg.visible &= below;
      model.rightLeg.visible &= below;
      model.hat.visible &= above;
      copy(model.hat, model.head);
      if (model instanceof PlayerModel<?> player) {
         copy(player.jacket, player.body);
         copy(player.leftSleeve, player.leftArm);
         copy(player.rightSleeve, player.rightArm);
         copy(player.leftPants, player.leftLeg);
         copy(player.rightPants, player.rightLeg);
         player.leftSleeve.visible &= above;
         player.rightSleeve.visible &= above;
         player.leftPants.visible &= below;
         player.rightPants.visible &= below;
      }
   }

   /**
    * A flat thing in the hand sinks onto its side while the body comes to rest. Held as in life, a sword would stand upright on the ground.
    *
    * @param how the turn that the item's own model has in the hand
    * @param ended the same body at rest: tells which side comes to lie on top
    */
   void layDown(PoseStack poseStack, HumanoidModel<?> model, HumanoidArm arm, Quaternionf how, float amount, BodyShape ended) {
      boolean left = arm == HumanoidArm.LEFT;
      // The way into the hand as ItemInHandLayer goes it
      Quaternionf hand = new Quaternionf().rotateX(-Mth.HALF_PI).rotateY(Mth.PI);
      PoseStack own = new PoseStack();
      model.translateToHand(arm, own);
      own.mulPose(hand);
      own.translate((left ? -1.0F : 1.0F) / 16.0F, 0.125F, -0.625F);
      Vector3f grip = own.last().pose().transformPosition(new Vector3f());
      Vector3f flat = how.transform(new Vector3f(0.0F, 0.0F, 1.0F));
      Vector3f across = own.last().pose().transformDirection(new Vector3f(flat)).normalize();
      Vector3f later = ended.towards(ended.place(left ? -5.0F : 5.0F, 22.0F, 0.0F), left ? ended.leftTo : ended.rightTo, -1.0F)
         .transform(FROM_BODY.transform(hand.transform(new Vector3f(flat))));
      // In a model y points down
      Quaternionf turn = new Quaternionf().rotationTo(across, new Vector3f(0.0F, later.y < 0.0F ? 1.0F : -1.0F, 0.0F));
      turn = new Quaternionf().slerp(turn, amount);
      float middle = (SOLE - (left ? this.leftTo : this.rightTo).y / Ragdoll.PX) / 16.0F;
      poseStack.translate(grip.x, grip.y - amount * Math.max(0.0F, grip.y - middle), grip.z);
      poseStack.mulPose(turn);
      poseStack.translate(-grip.x, -grip.y, -grip.z);
   }

   private static void copy(ModelPart to, ModelPart from) {
      to.x = from.x;
      to.y = from.y;
      to.z = from.z;
      to.xRot = from.xRot;
      to.yRot = from.yRot;
      to.zRot = from.zRot;
   }

   /** Something that lies on the ground below the body and does not turn with it. */
   void under(ModelPart part) {
      Vector3f at = new Vector3f(this.top).add(this.low).mul(0.5F);
      part.x = -at.x / Ragdoll.PX;
      part.y = SOLE - (this.lowest - 1.8F * Ragdoll.PX) / Ragdoll.PX;
      part.z = at.z / Ragdoll.PX;
      part.xRot = part.yRot = part.zRot = 0.0F;
   }

   /** The ragged end of a half with everything that sticks out of it. Without a skin texture for the torn trunk only bones are left. */
   static void tornEnd(PoseStack poseStack, Function<ResourceLocation, VertexConsumer> buffers, @Nullable ResourceLocation skinTexture, int light, BodyShape shape, float loose, int seed, boolean blood) {
      boolean upper = shape.part == Ragdoll.Part.UPPER;
      Vector3f middle = shape.place(0.0F, upper ? 21.0F : 12.0F, 0.0F);
      poseStack.pushPose();
      poseStack.translate(middle.x, middle.y, middle.z);
      poseStack.mulPose(shape.turn);
      poseStack.scale(-0.9375F, 0.9375F, 0.9375F);
      PoseStack.Pose pose = poseStack.last();
      float cut = upper ? -3.0F : 6.0F;
      Vector3f out = new Vector3f(0.0F, upper ? -1.0F : 1.0F, 0.0F), across = new Vector3f(1.0F, 0.0F, 0.0F), back = new Vector3f(0.0F, 0.0F, 1.0F);
      Vector3f at = new Vector3f(0.0F, cut / 16.0F, 0.0F);
      VertexConsumer gore = buffers.apply(CorpseGore.TEXTURE);
      if (skinTexture != null) {
         Vector3f down = shape.turn.conjugate(new Quaternionf()).transform(new Vector3f(0.0F, -1.0F, 0.0F));
         down.x = -down.x;
         Vector3f hang = new Vector3f(out).mul(1.0F - loose).fma(loose, down);
         hang.normalize();
         Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F), front = new Vector3f(0.0F, 0.0F, -1.0F);
         CorpseGore.wound(pose, gore, light, CorpseGore.CUT_PERSON, 8.0F, 4.0F, at, out, across, back, upper, seed, hang, blood);
         VertexConsumer skin = buffers.apply(skinTexture);
         CorpseGore.trunk(pose, skin, light, -1, cut, up, front, 8, 4, 0.0F, 16, 16, 6, 12, 64.0F, 64.0F, upper, seed);
         CorpseGore.trunk(pose, skin, light, -1, cut, up, front, 8, 4, 0.25F, 16, 32, 6, 12, 64.0F, 64.0F, upper, seed);
      } else {
         CorpseGore.bones(pose, gore, light, at, out, across, back, 0.25F, 0.125F, 8.0F, 4.0F, upper, seed);
      }

      poseStack.popPose();
   }
}
