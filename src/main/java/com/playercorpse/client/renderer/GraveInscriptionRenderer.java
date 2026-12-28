package com.playercorpse.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.playercorpse.block.GraveMarkerBlock;
import com.playercorpse.block.GraveMound;
import com.playercorpse.block.GraveStyle;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** The writing on the stone and the flowers in front of it. */
public final class GraveInscriptionRenderer implements BlockEntityRenderer<GraveMarkerBlockEntity> {
   public static final int LINE_HEIGHT = 10;
   public static final int COLOR = 0xFF101010;
   /** Sideways, towards the stone, turned by: for the first, second and third flower. */
   private static final float[][] FLOWER_PLACES = {{0.02F, -0.10F, 20.0F}, {-0.22F, -0.04F, -35.0F}, {0.24F, -0.06F, 65.0F}};
   private final Font font;
   private final ItemRenderer items;

   public GraveInscriptionRenderer(Context context) {
      this.font = context.getFont();
      this.items = context.getItemRenderer();
   }

   /** Size of the writing: so many font pixels are one block. */
   public static float pixelsPerBlock(GraveStyle style) {
      return style == GraveStyle.PET ? 128.0F : 112.0F;
   }

   public static int maxWidth() {
      return 72;
   }

   /** Height of the middle of the four lines above the ground. */
   public static float middle(GraveStyle style) {
      return (style == GraveStyle.PET ? 5.5F : 7.6F) / 16.0F;
   }

   /** Long lines are drawn smaller instead of being cut off. */
   public static float fit(int width) {
      return Math.min(1.0F, (float)maxWidth() / Math.max(1, width));
   }

   @Override
   public void render(GraveMarkerBlockEntity grave, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
      BlockState state = grave.getBlockState();
      GraveStyle style = state.getValue(GraveMarkerBlock.STYLE);
      pose.pushPose();
      pose.translate(0.5F, 0.0F, 0.5F);
      // From here on the stone stands behind and looks towards positive z
      pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(GraveMarkerBlock.FACING).toYRot()));
      if (style.hasInscription()) {
         this.renderLines(grave, style, pose, buffers, light);
      }

      float ground = state.getValue(GraveMarkerBlock.MOUND) == GraveMound.NONE ? 0.01F : (style == GraveStyle.PET ? 2.55F : 3.05F) / 16.0F;
      this.renderFlowers(grave, ground, pose, buffers, light);
      pose.popPose();
   }

   private void renderLines(GraveMarkerBlockEntity grave, GraveStyle style, PoseStack pose, MultiBufferSource buffers, int light) {
      pose.pushPose();
      pose.translate(0.0F, middle(style), -0.25F + 0.002F);
      float size = 1.0F / pixelsPerBlock(style);
      pose.scale(size, -size, size);
      for (int i = 0; i < GraveMarkerBlockEntity.LINES; i++) {
         FormattedCharSequence line = grave.getInscription(i).getVisualOrderText();
         int width = this.font.width(line);
         if (width > 0) {
            float fit = fit(width);
            pose.pushPose();
            pose.translate(0.0F, (i - GraveMarkerBlockEntity.LINES / 2.0F + 0.5F) * LINE_HEIGHT, 0.0F);
            pose.scale(fit, fit, 1.0F);
            this.font.drawInBatch(line, -width / 2.0F, -4.0F, COLOR, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, light);
            pose.popPose();
         }
      }

      pose.popPose();
   }

   private void renderFlowers(GraveMarkerBlockEntity grave, float ground, PoseStack pose, MultiBufferSource buffers, int light) {
      List<ItemStack> flowers = grave.getFlowers();
      for (int i = 0; i < Math.min(flowers.size(), FLOWER_PLACES.length); i++) {
         float[] place = FLOWER_PLACES[i];
         pose.pushPose();
         pose.translate(place[0], ground + 0.012F + i * 0.006F, 0.12F - place[1]);
         pose.mulPose(Axis.YP.rotationDegrees(place[2]));
         pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
         pose.scale(0.42F, 0.42F, 0.42F);
         this.items.renderStatic(flowers.get(i), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, grave.getLevel(), i);
         pose.popPose();
      }
   }

   @Override
   public int getViewDistance() {
      return 40;
   }
}
