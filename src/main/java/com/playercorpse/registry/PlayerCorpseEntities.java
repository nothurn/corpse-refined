package com.playercorpse.registry;

import com.playercorpse.entity.PetCorpseEntity;
import com.playercorpse.entity.PlayerCorpseEntity;
import com.playercorpse.entity.PlayerGraveMarkerEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PlayerCorpseEntities {
   public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, "playercorpse");
   public static final DeferredHolder<EntityType<?>, EntityType<PlayerCorpseEntity>> PLAYER_CORPSE = ENTITY_TYPES.register(
      "player_corpse",
      () -> Builder.of(PlayerCorpseEntity::new, MobCategory.MISC).sized(0.8F, 0.6F).noSummon().fireImmune().clientTrackingRange(10).build("player_corpse")
   );
   public static final DeferredHolder<EntityType<?>, EntityType<PlayerGraveMarkerEntity>> GRAVE_MARKER = ENTITY_TYPES.register(
      "grave_marker",
      () -> Builder.of(PlayerGraveMarkerEntity::new, MobCategory.MISC)
         .sized(0.75F, 1.3F)
         .noSummon()
         .fireImmune()
         .clientTrackingRange(10)
         .build("grave_marker")
   );

   public static final DeferredHolder<EntityType<?>, EntityType<PetCorpseEntity>> PET_CORPSE = ENTITY_TYPES.register(
      "pet_corpse",
      () -> Builder.<PetCorpseEntity>of(PetCorpseEntity::new, MobCategory.MISC).sized(0.8F, 0.4F).noSummon().fireImmune().clientTrackingRange(10).updateInterval(20).build("pet_corpse")
   );

   private PlayerCorpseEntities() {
   }
}
