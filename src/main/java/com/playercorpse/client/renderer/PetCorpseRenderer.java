package com.playercorpse.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.playercorpse.PetLook;
import com.playercorpse.entity.PetCorpseEntity;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/** Draws the animal with its own renderer, tipped over onto the side it fell to. */
public final class PetCorpseRenderer extends EntityRenderer<PetCorpseEntity> {
   private static final float FALL_TICKS = 11.0F;
   private static final float REBOUND_TICKS = 5.0F;
   private final Map<PetCorpseEntity, Body> bodies = new WeakHashMap<>();

   /** The animal and how much room its model takes while it stands. {@code animal} is null if it cannot be made. */
   private record Body(CompoundTag look, @Nullable LivingEntity animal, float left, float right, float height) {
   }

   public PetCorpseRenderer(Context context) {
      super(context);
   }

   @Override
   public void render(PetCorpseEntity corpse, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
      Body body = this.bodyOf(corpse);
      if (body.animal() == null) {
         return;
      }

      float age = corpse.getAge(partialTick);
      float tipped = tipped(age);
      float limp = Mth.clamp(age / FALL_TICKS, 0.0F, 1.0F);
      float yaw = corpse.getYRot() * Mth.DEG_TO_RAD;
      Vector3f stood = corpse.getStoodAt();
      int side = stood.x * Mth.cos(yaw) + stood.z * Mth.sin(yaw) > 0.0F ? -1 : 1;
      float edge = side > 0 ? body.left() : body.right();
      // It turns over the edge of its feet. In the end the middle of the lying body is where the corpse is
      float way = side * (edge + body.height() / 2.0F);
      pose.pushPose();
      pose.translate(
         Mth.lerp(limp, stood.x, -Mth.cos(yaw) * way),
         -corpse.buriedDepth(partialTick) * (body.left() + body.right()) * 1.1F,
         Mth.lerp(limp, stood.z, -Mth.sin(yaw) * way)
      );
      pose.mulPose(Axis.YP.rotation(-yaw));
      pose.translate(side * edge, 0.0F, 0.0F);
      pose.mulPose(Axis.ZP.rotationDegrees(-90.0F * side * tipped));
      pose.translate(-side * edge, 0.0F, 0.0F);
      this.draw(body.animal(), limp, pose, buffers, light);
      pose.popPose();
      super.render(corpse, entityYaw, partialTick, pose, buffers, light);
   }

   /** Slowly at first, then faster and faster, and one small rebound when it hits the ground. */
   private static float tipped(float age) {
      float fall = age / FALL_TICKS;
      if (fall < 1.0F) {
         return fall * fall;
      }

      float rebound = (age - FALL_TICKS) / REBOUND_TICKS;
      return rebound < 1.0F ? 1.0F - 0.05F * Mth.sin(rebound * Mth.PI) : 1.0F;
   }

   /** The legs give way and the head hangs. Everything else is the animal as it was. */
   private void draw(LivingEntity animal, float limp, PoseStack pose, MultiBufferSource buffers, int light) {
      animal.walkAnimation.setSpeed(0.3F * limp);
      animal.walkAnimation.update(0.0F, 1.0F);
      animal.setXRot(18.0F * limp);
      animal.xRotO = animal.getXRot();
      this.entityRenderDispatcher.getRenderer(animal).render(animal, 0.0F, 0.0F, pose, buffers, light);
   }

   private Body bodyOf(PetCorpseEntity corpse) {
      Body body = this.bodies.get(corpse);
      CompoundTag look = corpse.getLook();
      if (body == null || body.look() != look) {
         body = this.make(corpse, look);
         this.bodies.put(corpse, body);
      }

      return body;
   }

   private Body make(PetCorpseEntity corpse, CompoundTag look) {
      try {
         LivingEntity animal = PetLook.make(corpse.level(), look);
         if (animal != null) {
            animal.setPos(corpse.position());
            animal.setYBodyRot(0.0F);
            animal.yBodyRotO = 0.0F;
            animal.setYHeadRot(0.0F);
            animal.yHeadRotO = 0.0F;
            Measure measure = new Measure();
            this.draw(animal, 1.0F, new PoseStack(), type -> measure, 0);
            if (measure.top > 0.0F) {
               return new Body(look, animal, Math.max(0.0F, measure.left), Math.max(0.0F, -measure.right), measure.top);
            }
         }
      } catch (RuntimeException e) {
         // An animal of another mod that cannot be drawn without living. Its belongings and its grave still work
         LogUtils.getLogger().warn("Cannot draw the body of {}", look.getString("Type"), e);
      }

      return new Body(look, null, 0.0F, 0.0F, 0.0F);
   }

   @Override
   public ResourceLocation getTextureLocation(PetCorpseEntity corpse) {
      return TextureAtlas.LOCATION_BLOCKS;
   }

   /** Takes the vertices of one drawing and remembers only how far they reach. */
   private static final class Measure implements VertexConsumer {
      private float left = -Float.MAX_VALUE;
      private float right = Float.MAX_VALUE;
      private float top = -Float.MAX_VALUE;

      @Override
      public VertexConsumer addVertex(float x, float y, float z) {
         this.left = Math.max(this.left, x);
         this.right = Math.min(this.right, x);
         this.top = Math.max(this.top, y);
         return this;
      }

      @Override
      public VertexConsumer setColor(int red, int green, int blue, int alpha) {
         return this;
      }

      @Override
      public VertexConsumer setUv(float u, float v) {
         return this;
      }

      @Override
      public VertexConsumer setUv1(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer setUv2(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer setNormal(float x, float y, float z) {
         return this;
      }
   }
}
