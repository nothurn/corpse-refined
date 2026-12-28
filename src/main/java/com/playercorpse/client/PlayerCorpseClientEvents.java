package com.playercorpse.client;

import com.playercorpse.Fall;
import com.playercorpse.PlayerCorpseNetworking;
import com.playercorpse.block.entity.GraveMarkerBlockEntity;
import com.playercorpse.client.renderer.GraveInscriptionRenderer;
import com.playercorpse.client.renderer.GraveMarkerRenderer;
import com.playercorpse.client.renderer.PetCorpseRenderer;
import com.playercorpse.client.renderer.PlayerCorpseRenderer;
import com.playercorpse.client.screen.InscriptionScreen;
import com.playercorpse.client.screen.PlayerCorpseDeathHistoryScreen;
import com.playercorpse.client.screen.PlayerCorpseScreen;
import com.playercorpse.client.screen.PlayerCorpseSettingsScreen;
import com.playercorpse.entity.PlayerCorpseEntity;
import com.playercorpse.registry.PlayerCorpseBlockEntities;
import com.playercorpse.registry.PlayerCorpseEntities;
import com.playercorpse.registry.PlayerCorpseMenus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class PlayerCorpseClientEvents {
   private PlayerCorpseClientEvents() {
   }

   public static void registerModListeners(IEventBus modEventBus) {
      modEventBus.addListener(PlayerCorpseClientEvents::onRegisterRenderers);
      modEventBus.addListener(PlayerCorpseClientEvents::onRegisterLayerDefinitions);
      modEventBus.addListener(PlayerCorpseClientEvents::onRegisterMenuScreens);
      modEventBus.addListener(PlayerCorpseKeyBindings::onRegisterKeyMappings);
      NeoForge.EVENT_BUS.addListener(PlayerCorpseClientEvents::onRenderPlayer);
   }

   /** Whoever just died is lying there as a corpse already; the game's own tipping over would show the same person twice. */
   private static void onRenderPlayer(RenderPlayerEvent.Pre event) {
      Player player = event.getEntity();
      if (player.isDeadOrDying()
         && !player.level().getEntitiesOfClass(PlayerCorpseEntity.class, player.getBoundingBox().inflate(12.0),
            corpse -> corpse.tickCount < 200 && corpse.getBodyPose() != null && corpse.getOwnerUuid().filter(player.getUUID()::equals).isPresent()).isEmpty()) {
         event.setCanceled(true);
      }
   }

   public static void onRegisterRenderers(RegisterRenderers event) {
      event.registerEntityRenderer((EntityType)PlayerCorpseEntities.PLAYER_CORPSE.get(), PlayerCorpseRenderer::new);
      event.registerEntityRenderer((EntityType)PlayerCorpseEntities.GRAVE_MARKER.get(), GraveMarkerRenderer::new);
      event.registerEntityRenderer(PlayerCorpseEntities.PET_CORPSE.get(), PetCorpseRenderer::new);
      event.registerBlockEntityRenderer(PlayerCorpseBlockEntities.GRAVE_MARKER.get(), GraveInscriptionRenderer::new);
   }

   public static void onRegisterLayerDefinitions(RegisterLayerDefinitions event) {
      event.registerLayerDefinition(GraveMarkerRenderer.GRAVE_MARKER_LAYER, GraveMarkerRenderer::createBodyLayer);
   }

   public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
      event.register((MenuType)PlayerCorpseMenus.CORPSE_MENU.get(), PlayerCorpseScreen::new);
   }

   public static void handleDeathHistorySync(PlayerCorpseNetworking.DeathHistorySyncPayload payload) {
      Minecraft.getInstance().setScreen(
         new PlayerCorpseDeathHistoryScreen(payload.entries(), payload.graveMarkersEnabled(), payload.canManageGraveMarkers())
      );
   }

   public static void handleOpenInscription(PlayerCorpseNetworking.OpenInscriptionPayload payload) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level != null && minecraft.level.getBlockEntity(payload.grave()) instanceof GraveMarkerBlockEntity grave) {
         minecraft.setScreen(new InscriptionScreen(grave));
      }
   }

   public static void handleCorpsePose(PlayerCorpseNetworking.CorpsePosePayload payload) {
      if (Minecraft.getInstance().level != null && Minecraft.getInstance().level.getEntity(payload.entityId()) instanceof PlayerCorpseEntity corpse) {
         Fall pose = Fall.load(payload.pose());
         if (pose != null) {
            corpse.setBodyPose(pose, payload.age());
         }
      }
   }

   public static void handleGraveSettingsSync(PlayerCorpseNetworking.GraveSettingsSyncPayload payload) {
      if (Minecraft.getInstance().screen instanceof PlayerCorpseSettingsScreen settingsScreen) {
         settingsScreen.updateGraveSettings(payload.enabled(), payload.canManage());
      } else if (Minecraft.getInstance().screen instanceof PlayerCorpseDeathHistoryScreen historyScreen) {
         historyScreen.updateGraveSettings(payload.enabled(), payload.canManage());
      }
   }
}
