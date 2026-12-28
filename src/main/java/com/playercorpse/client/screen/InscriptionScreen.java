package com.playercorpse.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Lighting;
import com.playercorpse.PlayerCorpseNetworking;
import com.playercorpse.block.GraveMarkerBlock;
import com.playercorpse.block.GraveMound;
import com.playercorpse.block.GraveStyle;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.client.renderer.GraveInscriptionRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;

/** Writing on a gravestone. Works like a sign: up, down and enter change the line. */
public final class InscriptionScreen extends Screen {
   private final GraveMarkerBlockEntity grave;
   private final GraveStyle style;
   private final BlockState stone;
   private final String[] before = new String[GraveMarkerBlockEntity.LINES];
   private final String[] lines = new String[GraveMarkerBlockEntity.LINES];
   private TextFieldHelper field;
   private int line;
   private int ticks;

   public InscriptionScreen(GraveMarkerBlockEntity grave) {
      super(Component.translatable("playercorpse.inscription.title"));
      this.grave = grave;
      this.style = grave.getBlockState().getValue(GraveMarkerBlock.STYLE);
      this.stone = grave.getBlockState().setValue(GraveMarkerBlock.FACING, Direction.SOUTH).setValue(GraveMarkerBlock.MOUND, GraveMound.NONE);
      for (int i = 0; i < this.lines.length; i++) {
         this.before[i] = grave.getInscription(i).getString();
         this.lines[i] = this.before[i];
      }
   }

   @Override
   protected void init() {
      this.addRenderableWidget(
         Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).bounds(this.width / 2 - 100, this.height / 4 + 144, 200, 20).build()
      );
      int widest = GraveInscriptionRenderer.maxWidth();
      this.field = new TextFieldHelper(
         () -> this.lines[this.line],
         text -> this.lines[this.line] = text,
         TextFieldHelper.createClipboardGetter(this.minecraft),
         TextFieldHelper.createClipboardSetter(this.minecraft),
         text -> this.font.width(text) <= Math.max(widest, this.font.width(this.lines[this.line]))
      );
   }

   @Override
   public void tick() {
      this.ticks++;
      if (this.minecraft.player == null || !this.minecraft.player.isAlive() || this.grave.isRemoved() || this.minecraft.player.distanceToSqr(this.grave.getBlockPos().getCenter()) > 64.0) {
         this.onClose();
      }
   }

   @Override
   public boolean keyPressed(int key, int scanCode, int modifiers) {
      if (key == InputConstants.KEY_UP) {
         this.goTo(this.line - 1);
         return true;
      } else if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
         this.goTo(this.line + 1);
         return true;
      }

      return this.field.keyPressed(key) || super.keyPressed(key, scanCode, modifiers);
   }

   private void goTo(int newLine) {
      this.line = Math.floorMod(newLine, this.lines.length);
      this.field.setCursorToEnd();
   }

   @Override
   public boolean charTyped(char character, int modifiers) {
      this.field.charTyped(character);
      return true;
   }

   @Override
   public void removed() {
      List<Optional<String>> changed = new ArrayList<>();
      for (int i = 0; i < this.lines.length; i++) {
         changed.add(this.lines[i].equals(this.before[i]) ? Optional.empty() : Optional.of(this.lines[i]));
      }

      if (this.minecraft.getConnection() != null) {
         PacketDistributor.sendToServer(new PlayerCorpseNetworking.WriteInscriptionPayload(this.grave.getBlockPos(), changed));
      }
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      super.render(graphics, mouseX, mouseY, partialTick);
      graphics.drawCenteredString(this.font, this.title, this.width / 2, 40, 0xFFFFFF);
      float size = GraveInscriptionRenderer.pixelsPerBlock(this.style);
      float ground = this.height / 4.0F + 134.0F;
      graphics.pose().pushPose();
      graphics.pose().translate(this.width / 2.0F, ground, 50.0F);
      graphics.pose().pushPose();
      graphics.pose().scale(size, -size, size);
      graphics.pose().translate(-0.5F, 0.0F, -0.5F);
      Lighting.setupForFlatItems();
      this.minecraft
         .getBlockRenderer()
         .renderSingleBlock(this.stone, graphics.pose(), graphics.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
      graphics.flush();
      Lighting.setupFor3DItems();
      graphics.pose().popPose();
      graphics.pose().translate(0.0F, -GraveInscriptionRenderer.middle(this.style) * size, size);
      for (int i = 0; i < this.lines.length; i++) {
         this.renderLine(graphics, i);
      }

      graphics.pose().popPose();
   }

   private void renderLine(GuiGraphics graphics, int index) {
      String text = this.font.isBidirectional() ? this.font.bidirectionalShaping(this.lines[index]) : this.lines[index];
      float fit = GraveInscriptionRenderer.fit(this.font.width(text));
      int left = -this.font.width(text) / 2;
      graphics.pose().pushPose();
      graphics.pose().translate(0.0F, (index - this.lines.length / 2.0F + 0.5F) * GraveInscriptionRenderer.LINE_HEIGHT, 0.0F);
      graphics.pose().scale(fit, fit, 1.0F);
      graphics.drawString(this.font, text, left, -4, GraveInscriptionRenderer.COLOR, false);
      if (index == this.line) {
         int cursor = Math.min(this.field.getCursorPos(), text.length());
         int selection = Math.min(this.field.getSelectionPos(), text.length());
         int cursorX = left + this.font.width(text.substring(0, cursor));
         if (this.ticks / 6 % 2 == 0) {
            if (cursor < text.length()) {
               graphics.fill(cursorX, -5, cursorX + 1, 5, GraveInscriptionRenderer.COLOR);
            } else {
               graphics.drawString(this.font, "_", cursorX, -4, GraveInscriptionRenderer.COLOR, false);
            }
         }

         if (selection != cursor) {
            int selectionX = left + this.font.width(text.substring(0, selection));
            graphics.fill(RenderType.guiTextHighlight(), Math.min(cursorX, selectionX), -5, Math.max(cursorX, selectionX), 5, 0xFF0000FF);
         }
      }

      graphics.pose().popPose();
   }

   @Override
   public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      this.renderTransparentBackground(graphics);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }
}
