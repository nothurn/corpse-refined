# Changelog

All notable changes to Corpse: Refined are documented here.

## 2.3.0 - 2026-12-26

**Bury the dead yourself, and pets leave a body too.**

Server and players need the same version.

### Added

- Bury a corpse yourself: hold right-click with a shovel for three seconds. The body sinks into the ground and a gravestone takes its place, with everything it carried still inside. On stone it becomes a pile of stones. A single click still opens the corpse.
- You can write on the gravestone, just like on a sign. Right-click an empty grave of yours to change the text.
- Lay up to three flowers on a grave.
- Tamed animals stay where they died, with their own fur, collar, saddle and armor. They do not decay. Bury them with a shovel, or they get a small grave by themselves after one day. It shows their name and how many days you had together.
- Saddle, armor and chest contents of a pet lie in its body and later in its grave.
- If you die, your closest dog that is not told to sit goes to your corpse, sits down next to it and waits there until you come back.
- If The Crooked Crawler 1.3.0 or newer drags your body into its burrow, you find it there with everything in it. Up here the arrow still leads to the place where you died, and in the burrow it leads to your body.
- German translation for the new texts.
- Each part can be turned off in the config: `hand_burial_enabled`, `pet_corpses_enabled` and `loyal_dog_enabled`. Modpacks can leave out single animals with the entity type tag `playercorpse:no_pet_corpse`.

## 2.2.0 - Unreleased

### Changed

- The body falls now. It gives way at the knees, tips over and comes to rest with real joints, and it lies differently every time. On stairs, slopes, walls and edges it adapts to the ground. This works on its own, no other mod is needed.
- Everyone nearby sees the same body in the same pose, and it stays that way after a restart.
- If The Crooked Crawler 1.2.0 or newer tore you apart, the corpse is exactly the two halves you saw falling, in the same place.
- Wounds, bones, blood stains and pools have new textures. Stains lie flat on the ground and do not hang over an edge.
- Armor sits on the body from the first moment, and held swords and tools lie down flat with it.
- If you turn blood off in The Crooked Crawler, a torn corpse shows no blood and no bones either, only plain dark cuts.

### Fixed

- Fixed items lying loose on the ground when a corpse turned to ash on top of a flower, a torch or a crop. The grave now takes the closest free spot. Only if there is none nearby, thin grass or snow makes room for it.
- If there is no free spot at all, the corpse stays with its items until there is one.
- Dying in deep water puts the grave near the surface now, not on the sea floor.
- Graves no longer end up inside the spawn protection of a server, where only admins could open them.
- Clicks now go through an empty corpse, so you can reach what is behind it.
- With owner protection turned on, other players and explosions can no longer break a grave while it is locked.
- Axes now mine graves at the normal speed for wood.
- The HUD arrow to your corpse is back after you relog. It now stays until the corpse is opened, emptied or gone, and dying again without items no longer replaces it.
- Decaying corpses need far fewer textures now. Many corpses at once should stutter less.
- If you set the corpse timings to the exact old defaults (10.5 or 30 minutes in total), they are no longer reset at every start.
- A write-protected config file no longer stops the game from starting.
- The ash pile under a nearly decayed corpse is visible now.
- The title of the corpse and grave window is readable now. It used to be drawn outside the window.
- Pointing at an item in the corpse window shows its name and details again.

### Removed

- Removed the config options `decay_item_loss_enabled` and `decay_item_loss_percent`. They never did anything.

## 2.1.2

### Fixed

- Fixed an item duplication: a corpse window that stayed open after the player was moved far away or into another dimension, or after the corpse was unloaded, could still hand out items that were also kept in the corpse. The window now closes as soon as the corpse is gone, more than eight blocks away, or in another dimension.
- Items placed into the window of a corpse that had already decayed are no longer lost.
- The "take everything" button no longer works on a corpse window that is no longer valid.
- Fixed items coming back to the wrong slots after a corpse or grave was unloaded and loaded again, for example when you died far away. Armor with gaps (only a helmet and boots) ended up on the wrong body part, and partial stacks were merged. Every item now keeps its slot.
- Existing corpses and graves load without losing anything, but their items may still come back in different slots. Every new corpse keeps them exactly.
- Fixed a spare helmet, chestplate or shield in the inventory taking the place of the one you were wearing. Whatever was in the offhand, like torches or a totem, now goes back to the offhand.
- Armor you cannot put on because you already wear something else no longer takes the original slot of another item.

## 2.0.3 - Unreleased

### Fixed

- Grave recovery menus now close when the grave block is removed, its BlockEntity changes, or the player moves more than eight blocks away. This prevents items from being inserted into a detached inventory after another player mines the grave.

### Compatibility and verification

- Implemented and compiled for Minecraft 1.19.2 Forge, 1.20.1 Forge, and 1.21.1 NeoForge.
- A two-player in-game test is still required: one player keeps the grave open while another mines it, then both inventories and the dropped items are checked for loss or duplication.

## 2.0.2 - 2026-09-07

### Added

- Death History now opens a dedicated Corpse Settings submenu for grave options. Server operators can toggle future grave creation there; disabling it requires a prominently highlighted red confirmation, while regular players can see the current server rule without changing it.
- `grave_markers_enabled` can disable future grave creation entirely. When disabled, a finishing corpse drops its remaining contents safely instead of creating a grave. Existing grave blocks and legacy graves remain untouched until a player breaks them.

### Fixed

- Corpse placement now checks the visible lying body footprint and the fluid layer directly below it, preventing a corpse from being accepted with only part of its body supported while the remainder lies over lava or water.
- Empty corpses no longer jump directly from the fresh player model to a complete skeleton after `empty_decay_ticks`. They now enter the normal shroud build, full-cover, and erosion sequence so the model swap remains hidden and gradual.
- A corpse no longer keeps rendering the item held at death after the corresponding loot has been removed.
- The ash pile now finishes forming at 86% of the final phase; all skeleton model parts are then hidden for a 14%-long grounded pile-only ending, so sparse texture remnants cannot float in the air near the transition without cutting off the earlier decay.
- Ash particles are sampled along the corpse's rotated head-to-feet and shoulder axes instead of its axis-aligned hitbox, keeping the effect on top of the lying model.
- Grave markers are now real blocks with wooden hardness and axe mining behavior, not attackable entities. Breaking the block drops both stored inventory containers exactly once, while right-clicking still opens the recovery screen.
- Legacy entity graves in existing worlds migrate into the persistent block form when loaded.
- Grave blocks never remove themselves, including after their inventory is emptied or grave creation is disabled. They remain as persistent memorials until a player breaks them.

### Compatibility and verification

- The fixes are implemented for Minecraft 1.19.2 Forge, 1.20.1 Forge, and 1.21.1 NeoForge.
- Clean builds, placement/erosion regression checks, packaged-resource checks, and bytecode checks pass for all three versions.
- Confirmed in Forge 1.20.1 before this follow-up: safe lava-death placement, captured corpse inventory, the gradual body-to-skeleton sequence, and grave creation. The revised particle axis, structural pile-only ending, block mining, persistence, and drop behavior still require an in-game retest.
- Forge 1.19.2 and NeoForge 1.21.1 still require their own complete gameplay pass. This section must receive a release date only after those checks pass.

## 2.0.1 - 2026-08-30

Minecraft 1.21.1 / NeoForge 21.1

### Added

- Ash particles and a small ash pile now accompany the final skeleton decay.
- Configurable environmental decay: water speeds decay up and freezing biomes slow it down.
- Server owners can optionally leave an empty memorial grave marker after decay; this remains disabled by default.

### Changed

- The default full decay cycle now lasts 15 minutes under normal conditions.
- Exact former 10.5- and 30-minute default presets are migrated to the new timing, while custom phase timings remain untouched.
- Skeleton decay now uses progressive pixel erosion instead of shrinking, hiding, or deforming whole body parts.
- Empty corpses still complete their shortened decay without creating a grave marker by default. Corpses containing loot continue to transfer it safely into a grave marker at the end.

### Fixed

- Corpses no longer spawn submerged in lava or water solely because the fluid block has no solid collision shape.
- The complete lying-corpse hitbox is checked during placement, preventing corpses from intersecting nearby walls.
- Unsafe saved corpses and grave markers are relocated to a nearby dry position when their chunk loads.
- Death History and overflow drops now use the corpse's verified final position.
- The skeleton skull no longer gains a second outer shell, samples the ash-pile texture, changes shape, or moves independently during decay.
- The first ash stage now matches the intact skeleton, removing the visual pop at the start of the ash phase.
- Skeleton pixels retain their bone colour until they erode instead of gaining a pale overlay.
- The corpse direction arrow disappears immediately when the tracked corpse is opened, including after reconnecting.

### Recovery and verification

- Existing inaccessible corpses and grave markers are recovered automatically when possible, provided the entity still exists in the world.
- Confirmed in game: a corpse created by dying in lava spawned safely beside the lava lake and remained visible and accessible.
- Verified with a clean Gradle build, texture regression checks, and placement checks for lava, wall intersections, unsupported fluid pools, and saved grave markers.
