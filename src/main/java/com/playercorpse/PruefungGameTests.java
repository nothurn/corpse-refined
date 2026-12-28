package com.playercorpse;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
import net.minecraft.nbt.CompoundTag;
import com.playercorpse.entity.*;
import com.playercorpse.menu.PlayerCorpseMenu;
import com.playercorpse.registry.PlayerCorpseEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

@GameTestHolder("playercorpse")
public final class PruefungGameTests {
    // ---- gemeinsamer Teil ----
    static PlayerCorpseEntity corpse(ServerLevel level, BlockPos o) {
        PlayerCorpseEntity c = PlayerCorpseEntities.PLAYER_CORPSE.get().create(level);
        c.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 1.5);
        c.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 10));
        level.addFreshEntity(c);
        return c;
    }
    static ServerPlayer at(GameTestHelper h, BlockPos o) {
        ServerPlayer p = mock(h.getLevel()); p.setGameMode(GameType.SURVIVAL); p.setNoGravity(true);
        p.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5);
        return p;
    }
    static BlockPos origin(GameTestHelper h) { return h.absolutePos(new BlockPos(0, 3, 0)); }
    static boolean open(ServerPlayer p) { return p.containerMenu instanceof PlayerCorpseMenu; }
    /** Wie Minecraft selbst: Klicks auf ein ungueltiges Fenster werden verworfen (ServerGamePacketListenerImpl). */
    static void shiftClickAll(ServerPlayer p, Item item) {
        if (!open(p)) return;
        var hits = new java.util.ArrayList<Integer>();
        for (int i = 0; i < p.containerMenu.slots.size(); i++) if (p.containerMenu.getSlot(i).getItem().is(item)) hits.add(i);
        for (int i : hits) if (open(p) && p.containerMenu.stillValid(p)) p.containerMenu.clicked(i, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, p);
    }
    static int have(ServerPlayer p, Item item) { return p.getInventory().countItem(item); }
    static int ground(ServerLevel l, BlockPos o, Item item) {
        return l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(6)).stream().filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }
    static void check(GameTestHelper h, ServerPlayer p, boolean ok, String msg) {
        System.out.println("PRUEFUNG " + (ok ? "OK     " : "FEHLER ") + msg);
        h.getLevel().getServer().getPlayerList().remove(p);
        if (ok) h.succeed(); else h.fail(msg);
    }

    // ---- Paket 1: Nr. 9, 19, 20, 21, 22, 24, 25 ----
    static void fill(ServerLevel l, BlockPos a, BlockPos b, net.minecraft.world.level.block.state.BlockState s) { for (BlockPos q : BlockPos.betweenClosed(a, b)) l.setBlock(q, s, 2 | 16); }
    static net.minecraft.world.level.block.state.BlockState bs(net.minecraft.world.level.block.Block b) { return b.defaultBlockState(); }
    static void room(ServerLevel l, BlockPos o) { fill(l, o.offset(-10, -8, -10), o.offset(10, 6, 10), bs(net.minecraft.world.level.block.Blocks.AIR)); }
    static net.minecraft.nbt.ListTag lst(CompoundTag t, String k) { return t.getList(k, 10); }
    static PlayerCorpseEntity ash(ServerLevel l, PlayerCorpseEntity c) { var t = save(c); t.putString("DecayPhase", "ASH"); t.putDouble("PhaseTicks", 9.0E9); c.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); var n = load(t, l); l.addFreshEntity(n); n.tick(); return n; }
    static BlockPos grave(ServerLevel l, BlockPos m, int r) { for (BlockPos q : BlockPos.betweenClosed(m.offset(-r, -r, -r), m.offset(r, r, r))) if (l.getBlockEntity(q) instanceof com.playercorpse.block.entity.GraveMarkerBlockEntity) return q.immutable(); return null; }
    static int inGrave(ServerLevel l, BlockPos q) { if (q == null) return 0; var t = l.getBlockEntity(q).saveWithFullMetadata(l.registryAccess()); int n = 0; for (var x : lst(t, "Items")) n += count((CompoundTag) x); return n; }
    static int count(CompoundTag t) { return t.getInt("count"); }
    /** Alter Code: Feld ACTIVE_CORPSE; neuer Code: isTracking(). */
    static boolean active(ServerPlayer p) { try { try { var f = PlayerCorpseCorpseTracker.class.getDeclaredField("ACTIVE_CORPSE"); f.setAccessible(true); return ((java.util.Map<?, ?>) f.get(null)).containsKey(p.getUUID()); } catch (NoSuchFieldException e) { return (boolean) PlayerCorpseCorpseTracker.class.getMethod("isTracking", net.minecraft.server.MinecraftServer.class, java.util.UUID.class).invoke(null, net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer(), p.getUUID()); } } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }

    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t1_grab_auf_blume_und_fackel(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(20); var p = at(h, o); room(l, o); String s = ""; boolean ok = true;
        for (var b : new net.minecraft.world.level.block.Block[]{net.minecraft.world.level.block.Blocks.POPPY, net.minecraft.world.level.block.Blocks.TORCH, net.minecraft.world.level.block.Blocks.WHEAT}) {
            fill(l, o.offset(-1, -1, 0), o.offset(1, -1, 2), bs(b == net.minecraft.world.level.block.Blocks.WHEAT ? net.minecraft.world.level.block.Blocks.FARMLAND : net.minecraft.world.level.block.Blocks.GRASS_BLOCK)); l.setBlock(o.offset(0, 0, 1), bs(b), 2 | 16);
            var c = ash(l, corpse(l, o)); BlockPos g = grave(l, o, 6); int in = inGrave(l, g), gr = ground(l, o, Items.DIAMOND); boolean plant = b == net.minecraft.world.level.block.Blocks.WHEAT ? !(l.getBlockEntity(o.offset(0, 0, 1)) instanceof com.playercorpse.block.entity.GraveMarkerBlockEntity) : l.getBlockState(o.offset(0, 0, 1)).is(b);
            boolean good = g != null && in == 10 && gr == 0 && plant && c.isRemoved(); ok &= good; s += " [" + b.getDescriptionId() + ": Grab=" + (g == null ? "keins" : "ja, Abstand " + g.distManhattan(o.offset(0, 0, 1))) + ", Diamanten im Grab=" + in + ", am Boden=" + gr + ", Pflanze steht noch=" + plant + "]";
            if (g != null) l.removeBlock(g, false); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(8)).forEach(Entity::discard);
        }
        fill(l, o.offset(-1, -1, 0), o.offset(1, 0, 2), bs(net.minecraft.world.level.block.Blocks.AIR)); check(h, p, ok, "t1 Nr.9 Grab, wo etwas waechst:" + s);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t2_kein_platz_leiche_bleibt(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(45); var p = at(h, o); var A = bs(net.minecraft.world.level.block.Blocks.AIR);
        fill(l, o.offset(-9, -9, -9), o.offset(9, 9, 9), bs(net.minecraft.world.level.block.Blocks.STONE)); fill(l, o.offset(-1, -1, 0), o.offset(1, -1, 2), bs(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)); fill(l, o.offset(-1, 0, 0), o.offset(1, 0, 2), bs(net.minecraft.world.level.block.Blocks.POPPY));
        var c = ash(l, corpse(l, o)); boolean stays = !c.isRemoved() && c.getInventory().countItem(Items.DIAMOND) == 10; int gr = ground(l, o, Items.DIAMOND);
        l.setBlock(o.offset(0, 0, 1), A, 2 | 16); if (stays) for (int i = 0; i < 450 && !c.isRemoved(); i++) c.tick(); BlockPos g = grave(l, o, 4); int in = inGrave(l, g);
        fill(l, o.offset(-9, -9, -9), o.offset(9, 9, 9), A); check(h, p, stays && gr == 0 && in == 10 && c.isRemoved(), "t2 Nr.9 gar kein Platz: Leiche bleibt liegen=" + stays + ", am Boden=" + gr + "; danach Platz frei gemacht: Diamanten im Grab=" + in);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t3_ueber_wasser(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(75); var p = at(h, o); room(l, o); room(l, o.above(12)); var A = bs(net.minecraft.world.level.block.Blocks.AIR);
        fill(l, o.offset(-10, -8, -10), o.offset(10, -1, 10), bs(net.minecraft.world.level.block.Blocks.STONE)); fill(l, o.offset(-9, -7, -9), o.offset(9, -1, 9), bs(net.minecraft.world.level.block.Blocks.WATER));
        var c = ash(l, corpse(l, o)); BlockPos g = null; for (BlockPos q : BlockPos.betweenClosed(o.offset(-6, -8, -6), o.offset(6, 6, 6))) if (l.getBlockEntity(q) instanceof com.playercorpse.block.entity.GraveMarkerBlockEntity) g = q.immutable(); int in = inGrave(l, g);
        fill(l, o.offset(-10, -8, -10), o.offset(10, -1, 10), A); if (g != null) l.removeBlock(g, false); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(10)).forEach(Entity::discard);
        check(h, p, g != null && g.getY() >= o.getY() && in == 10, "t3 Nr.9 Tod ueber 7 Bloecke tiefem Wasser: Grab " + (g == null ? "keins" : (g.getY() - o.getY()) + " zur Wasseroberflaeche") + ", Diamanten im Grab=" + in);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t4_normaler_boden(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(100); var p = at(h, o); room(l, o); fill(l, o.offset(-3, -1, -3), o.offset(3, -1, 3), bs(net.minecraft.world.level.block.Blocks.STONE));
        var c = ash(l, corpse(l, o)); BlockPos g = grave(l, o, 4); int in = inGrave(l, g); if (g != null) l.removeBlock(g, false); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(8)).forEach(Entity::discard);
        fill(l, o.offset(-3, -1, -3), o.offset(3, -1, 3), bs(net.minecraft.world.level.block.Blocks.AIR)); check(h, p, o.offset(0, 0, 1).equals(g) && in == 10, "t4 normaler Boden: Grab genau an der Leiche=" + o.offset(0, 0, 1).equals(g) + ", Diamanten=" + in);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t5_besitzerschutz_grab(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(115); var p = at(h, o); room(l, o); var own = at(h, o); var G = com.playercorpse.registry.PlayerCorpseBlocks.GRAVE_MARKER.get().defaultBlockState(); var cfg = PlayerCorpseConfig.OWNER_ONLY_LOOT_SECONDS; var before = cfg.get(); String s = ""; boolean ok = true;
        Runnable put = () -> { l.setBlock(o, bs(net.minecraft.world.level.block.Blocks.AIR), 2); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(8)).forEach(Entity::discard); l.setBlock(o, G, 2); var g = (com.playercorpse.block.entity.GraveMarkerBlockEntity) l.getBlockEntity(o); var i = new SimpleContainer(36); i.setItem(0, new ItemStack(Items.DIAMOND, 10)); g.transferFrom(i, new SimpleContainer(5), new int[36]); g.copyOwnerAndDeathMetadata(own.getUUID(), "Besitzer", "", System.currentTimeMillis() / 1000L); };
        try {
            cfg.set(3600L); put.run(); p.gameMode.destroyBlock(o); boolean a = l.getBlockState(o).is(G.getBlock()) && inGrave(l, o) == 10; s += " Fremder baut ab: Grab steht noch=" + a; ok &= a;
            put.run(); l.explode(null, o.getX() + 0.5, o.getY() + 1.5, o.getZ() + 0.5, 4.0F, Level.ExplosionInteraction.TNT); boolean b = l.getBlockState(o).is(G.getBlock()) && inGrave(l, o) == 10; s += ", TNT daneben: steht noch=" + b; ok &= b;
            put.run(); own.gameMode.destroyBlock(o); boolean c = !l.getBlockState(o).is(G.getBlock()) && ground(l, o, Items.DIAMOND) == 10; s += ", Besitzer baut ab: geht=" + c; ok &= c;
            cfg.set(0L); put.run(); p.gameMode.destroyBlock(o); boolean d = !l.getBlockState(o).is(G.getBlock()) && ground(l, o, Items.DIAMOND) == 10; s += ", ohne Schutz (Standard) baut Fremder ab: geht=" + d; ok &= d;
        } finally { cfg.set(before); l.setBlock(o, bs(net.minecraft.world.level.block.Blocks.AIR), 2); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(8)).forEach(Entity::discard); }
        l.getServer().getPlayerList().remove(own); check(h, p, ok, "t5 Nr.20 Besitzerschutz:" + s);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t6_axt(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h); var p = at(h, o); var G = com.playercorpse.registry.PlayerCorpseBlocks.GRAVE_MARKER.get().defaultBlockState(); float hand = p.getDestroySpeed(G); p.getInventory().setItem(p.getInventory().selected, new ItemStack(Items.IRON_AXE)); float axe = p.getDestroySpeed(G);
        float wood = p.getDestroySpeed(bs(net.minecraft.world.level.block.Blocks.OAK_PLANKS));
        check(h, p, axe > hand * 3, "t6 Nr.21 Axt am Grab: Tempo Hand=" + hand + ", Eisenaxt=" + axe + " (Eisenaxt an Eichenbrettern zum Vergleich=" + wood + ", Auswahl " + p.getMainHandItem() + ")");
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t7_pfeil_nach_neuladen(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h); var p = at(h, o); var c = corpse(l, o); c.setOwner(p.getUUID(), "Pruefer"); PlayerCorpseCorpseTracker.setActiveCorpse(p, l, c); boolean a = active(p);
        var t = save(c); c.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); var n = load(t, l); l.addFreshEntity(n); n.interact(p, InteractionHand.MAIN_HAND); boolean b = active(p); p.closeContainer(); n.getInventory().clearContent(); n.discard();
        check(h, p, a && !b, "t7 Nr.19 Leiche entladen, neu geladen, geoeffnet: Pfeil vorher=" + a + ", nachher noch da=" + b);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t8_pfeil_nach_neustart(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h); var p = at(h, o); var c = corpse(l, o); c.setOwner(p.getUUID(), "Pruefer"); PlayerCorpseCorpseTracker.setActiveCorpse(p, l, c);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p)); net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(p)); boolean in = active(p);
        c.getInventory().clearContent(); c.discard();
        h.runAfterDelay(50, () -> { boolean gone = !active(p); check(h, p, in && gone, "t8 Nr.19 aus- und einloggen: Pfeil wieder da=" + in + "; Leiche danach verschwunden: Pfeil weg=" + gone); });
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void t9_weniger_bilder(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h); var p = at(h, o); var c = corpse(l, o); var t = save(c); t.putString("DecayPhase", "EROSION"); t.putDouble("PhaseTicks", 900.0); c.discard(); var n = load(t, l); n.tick(); float first = n.getPhaseProgress(); var seen = new java.util.HashSet<Float>();
        for (int i = 0; i < 360; i++) { n.tick(); seen.add(n.getPhaseProgress()); } float last = n.getPhaseProgress(); n.getInventory().clearContent(); n.discard();
        check(h, p, seen.size() <= 60 && last - first > 0.09F && last - first < 0.17F, "t9 Nr.22 Verfall ueber 360 Ticks: " + seen.size() + " verschiedene Zwischenstaende (jeder baut ein neues Bild), Fortschritt " + first + " -> " + last);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void ta_alte_zeiten_bleiben(GameTestHelper h) {
        var p = at(h, origin(h)); var C = new java.util.ArrayList<net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Long>>(java.util.List.of(PlayerCorpseConfig.HOLD_FRESH_TICKS, PlayerCorpseConfig.DECAY_TICKS, PlayerCorpseConfig.HOLD_FULL_SHROUD_TICKS, PlayerCorpseConfig.SHROUD_EROSION_TICKS, PlayerCorpseConfig.HOLD_FULL_SKELETON_TICKS, PlayerCorpseConfig.ASH_TICKS)); var old = C.stream().map(x -> x.get()).toList(); long[] v = {12000, 6000, 6000, 6000, 3600, 2400};
        PlayerCorpseConfig.migrateDecayDefaults(); for (int i = 0; i < 6; i++) C.get(i).set(v[i]);
        try { var f = PlayerCorpseConfig.class.getDeclaredField("decayDefaultsChecked"); f.setAccessible(true); f.setBoolean(null, false); } catch (Exception e) { }
        PlayerCorpseConfig.migrateDecayDefaults(); boolean ok = true; for (int i = 0; i < 6; i++) ok &= C.get(i).get() == v[i]; long now = C.get(0).get(); for (int i = 0; i < 6; i++) C.get(i).set(old.get(i));
        check(h, p, ok, "ta Nr.24 selbst eingetragene 30 Minuten nach dem naechsten Start: bleiben=" + ok + " (hold_fresh=" + now + ")");
    }

    // ---- 2.3.0: begraben, Haustiere, treuer Hund ----
    static final net.minecraft.world.level.block.state.BlockState LUFT = bs(net.minecraft.world.level.block.Blocks.AIR);
    /** Der Testplatz liegt zufaellig zu den Chunkgrenzen, deshalb die Nachbarn mitladen. */
    static void boden(ServerLevel l, BlockPos o, net.minecraft.world.level.block.Block b) { for (int x = -16; x <= 16; x += 16) for (int z = -16; z <= 16; z += 16) l.setChunkForced((o.getX() + x) >> 4, (o.getZ() + z) >> 4, true); room(l, o); fill(l, o.offset(-5, -1, -5), o.offset(5, -1, 5), bs(b)); }
    static void hand(ServerPlayer p, Item i) { p.getInventory().setItem(p.getInventory().selected, new ItemStack(i)); }
    static com.playercorpse.block.entity.GraveMarkerBlockEntity be(ServerLevel l, BlockPos g) { return g == null ? null : (com.playercorpse.block.entity.GraveMarkerBlockEntity) l.getBlockEntity(g); }
    static String schrift(com.playercorpse.block.entity.GraveMarkerBlockEntity g) { var x = new java.util.StringJoiner("|"); for (int i = 0; i < 4; i++) x.add(g.getInscription(i).getString()); return x.toString(); }
    /** Haelt die rechte Maustaste: alle vier Ticks ein Klick. */
    static int graben(Entity e, ServerPlayer p, int ticks) { for (int i = 0; i < ticks && !e.isRemoved(); i++) { if (i % 4 == 0) e.interact(p, InteractionHand.MAIN_HAND); e.tick(); if (e.isRemoved()) return i + 1; } return -1; }
    static void weg(ServerLevel l, BlockPos o) { BlockPos g; while ((g = grave(l, o, 6)) != null) { l.removeBlock(g, false); } fill(l, o.offset(-6, -1, -6), o.offset(6, 6, 6), LUFT); l.getEntitiesOfClass(Entity.class, new AABB(o).inflate(9), e -> !(e instanceof ServerPlayer)).forEach(e -> { if (e instanceof PlayerCorpseEntity c) c.getInventory().clearContent(); if (e instanceof PetCorpseEntity c) c.getBelongings().clearContent(); e.discard(); }); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(9)).forEach(Entity::discard); }

    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void tb_von_hand_begraben(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(130); var p = at(h, o); String s = ""; boolean ok = true;
        for (var b : new net.minecraft.world.level.block.Block[]{net.minecraft.world.level.block.Blocks.GRASS_BLOCK, net.minecraft.world.level.block.Blocks.SAND, net.minecraft.world.level.block.Blocks.STONE}) {
            boden(l, o, b == net.minecraft.world.level.block.Blocks.SAND ? net.minecraft.world.level.block.Blocks.SANDSTONE : b); if (b == net.minecraft.world.level.block.Blocks.SAND) { fill(l, o.offset(-5, -2, -5), o.offset(5, -2, 5), bs(net.minecraft.world.level.block.Blocks.STONE)); fill(l, o.offset(-5, -1, -5), o.offset(5, -1, 5), bs(b)); }
            hand(p, Items.IRON_SHOVEL); var c = corpse(l, o); c.setOwner(p.getUUID(), "Pruefer"); int t = graben(c, p, 100); BlockPos g = grave(l, o, 4); var e = be(l, g); var st = g == null ? null : l.getBlockState(g);
            boolean good = t >= 55 && t <= 75 && e != null && inGrave(l, g) == 10 && ground(l, o, Items.DIAMOND) == 0 && st.getValue(com.playercorpse.block.GraveMarkerBlock.STYLE) == com.playercorpse.block.GraveStyle.STONE && schrift(e).equals("|Pruefer||") && p.getMainHandItem().getDamageValue() == 3 && !open(p);
            ok &= good; s += " [" + b.getDescriptionId() + ": nach " + t + " Ticks, " + (st == null ? "kein Grab" : st.getValue(com.playercorpse.block.GraveMarkerBlock.MOUND) + ", Diamanten=" + inGrave(l, g) + ", Schrift=" + schrift(e) + ", Schaufel -" + p.getMainHandItem().getDamageValue()) + ", Fenster offen=" + open(p) + "]"; weg(l, o); fill(l, o.offset(-5, -2, -5), o.offset(5, -2, 5), LUFT);
        }
        check(h, p, ok, "tb mit der Schaufel begraben:" + s);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void tc_einzelklick_und_abbruch(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(145); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); hand(p, Items.IRON_SHOVEL);
        var c = corpse(l, o); c.interact(p, InteractionHand.MAIN_HAND); for (int i = 0; i < 12; i++) c.tick(); boolean klick = open(p); p.closeContainer();
        int t = graben(c, p, 30); float tief = c.buriedDepth(1); for (int i = 0; i < 40; i++) c.tick(); float danach = c.buriedDepth(1); boolean zu = !open(p) && !c.isRemoved() && t < 0;
        hand(p, Items.STICK); c.interact(p, InteractionHand.MAIN_HAND); boolean ohne = open(p); p.closeContainer(); hand(p, Items.IRON_SHOVEL);
        PlayerCorpseConfig.HAND_BURIAL_ENABLED.set(false); c.interact(p, InteractionHand.MAIN_HAND); boolean aus = open(p); p.closeContainer(); PlayerCorpseConfig.HAND_BURIAL_ENABLED.set(true); weg(l, o);
        check(h, p, klick && zu && tief > 0.3F && danach == 0 && ohne && aus, "tc einmal klicken oeffnet=" + klick + "; losgelassen bei Tiefe " + tief + ", danach wieder " + danach + ", kein Fenster=" + zu + "; Stock oeffnet sofort=" + ohne + "; abgeschaltet oeffnet sofort=" + aus);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void td_schutz_und_platz(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(160); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); hand(p, Items.IRON_SHOVEL); var c = corpse(l, o);
        java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> nein = e -> { if (e.getEntity() == p) e.setCanceled(true); }; net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class, nein);
        graben(c, p, 70); net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(nein); boolean schutz = !c.isRemoved() && grave(l, o, 6) == null && c.getInventory().countItem(Items.DIAMOND) == 10 && l.getBlockState(o.offset(0, 0, 1)).isAir();
        p.setGameMode(GameType.ADVENTURE); for (int i = 0; i < 20; i++) c.tick(); c.interact(p, InteractionHand.MAIN_HAND); boolean abenteuer = open(p); p.closeContainer(); weg(l, o);
        check(h, p, schutz && abenteuer, "td fremdes Grundstueck: Leiche bleibt mit allem, kein Grab=" + schutz + "; Abenteuermodus graebt nicht=" + abenteuer);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void te_esel_mit_kiste(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(175); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
        var d = EntityType.DONKEY.create(l); d.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); d.setTamed(true); d.setOwnerUUID(p.getUUID()); d.getSlot(499).set(new ItemStack(Items.CHEST)); d.equipSaddle(new ItemStack(Items.SADDLE), null); d.getSlot(501).set(new ItemStack(Items.EMERALD, 7)); d.setCustomName(net.minecraft.network.chat.Component.literal("Bruno")); l.addFreshEntity(d);
        d.getPersistentData().putLong("playercorpse_since_game_time", l.getGameTime() - 5 * 24000L - 10); d.getPersistentData().putLong("playercorpse_since_day_time", l.getDayTime() - 100);
        d.hurt(l.damageSources().generic(), 1000.0F);
        h.runAfterDelay(4, () -> {
            var cs = l.getEntitiesOfClass(PetCorpseEntity.class, new AABB(o).inflate(6)); boolean da = cs.size() == 1; var c = da ? cs.get(0) : null; boolean tierWeg = d.isRemoved();
            boolean drin = da && c.getBelongings().countItem(Items.SADDLE) == 1 && c.getBelongings().countItem(Items.EMERALD) == 7 && c.getBelongings().countItem(Items.CHEST) == 1; int bs = ground(l, o, Items.SADDLE) + ground(l, o, Items.EMERALD) + ground(l, o, Items.CHEST), leder = ground(l, o, Items.LEATHER) + (da ? c.getBelongings().countItem(Items.LEATHER) : 0);
            boolean seh = da && PetLook.make(l, c.getLook()) instanceof net.minecraft.world.entity.animal.horse.Donkey x && x.isSaddled() && x.hasChest() && x.getCustomName().getString().equals("Bruno");
            boolean abgelegt = false, laden = false; String text = ""; int im = 0; int t = -1;
            if (da) { c.getBelongings().removeItemType(Items.SADDLE, 1); for (int i = 0; i < 12; i++) { c.tickCount++; c.tick(); } abgelegt = PetLook.make(l, c.getLook()) instanceof net.minecraft.world.entity.animal.horse.Donkey x && !x.isSaddled() && x.hasChest();
                var tag = save(c); c.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); var n = (PetCorpseEntity) EntityType.create(tag, l).orElseThrow(); l.addFreshEntity(n); laden = n.getBelongings().countItem(Items.EMERALD) == 7 && n.getPetName().getString().equals("Bruno") && PetLook.make(l, n.getLook()) != null && n.getBbWidth() == c.getBbWidth();
                hand(p, Items.IRON_SHOVEL); t = graben(n, p, 100); var g = grave(l, o, 5); if (g != null) { text = schrift(be(l, g)) + " " + l.getBlockState(g).getValue(com.playercorpse.block.GraveMarkerBlock.STYLE); im = inGrave(l, g); } }
            weg(l, o); check(h, p, da && tierWeg && drin && bs == 0 && seh && abgelegt && laden && t > 50 && text.equals("|Bruno|5 days together| PET") && im == 8, "te Esel: Leiche=" + da + ", Tier weg=" + tierWeg + ", Habe drin=" + drin + ", davon am Boden=" + bs + " (Leder=" + leder + "), sieht aus wie er=" + seh + ", Sattel abgenommen=" + abgelegt + ", nach Neuladen gleich=" + laden + ", begraben nach " + t + ": " + text + ", Dinge im Grab=" + im);
        });
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void tf_wolf_und_andere(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(190); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); String s = ""; 
        var w = EntityType.WOLF.create(l); w.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); w.tame(p); w.setBodyArmorItem(new ItemStack(Items.WOLF_ARMOR)); w.setDropChance(EquipmentSlot.BODY, 2.0F); l.addFreshEntity(w); boolean gemerkt = w.getPersistentData().contains("playercorpse_since_game_time");
        var wild = EntityType.WOLF.create(l); wild.setPos(o.getX() - 2.5, o.getY(), o.getZ() + 0.5); l.addFreshEntity(wild); var leer = EntityType.CAT.create(l); leer.setPos(o.getX() + 3.5, o.getY(), o.getZ() + 0.5); leer.tame(p); l.addFreshEntity(leer);
        wild.hurt(l.damageSources().generic(), 1000.0F); leer.hurt(l.damageSources().fellOutOfWorld(), 1000.0F); w.setBodyArmorItem(ItemStack.EMPTY); w.setBodyArmorItem(new ItemStack(Items.WOLF_ARMOR)); w.setHealth(1.0F); w.hurt(l.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC), 1000.0F);
        h.runAfterDelay(4, () -> { var cs = l.getEntitiesOfClass(PetCorpseEntity.class, new AABB(o).inflate(6)); boolean eine = cs.size() == 1; boolean panzer = eine && cs.get(0).getBelongings().countItem(Items.WOLF_ARMOR) == 1 && ground(l, o, Items.WOLF_ARMOR) == 0;
            boolean aussehen = eine && PetLook.make(l, cs.get(0).getLook()) instanceof net.minecraft.world.entity.animal.Wolf x && x.isTame() && x.getBodyArmorItem().is(Items.WOLF_ARMOR) && x.isAlive();
            var alt = PlayerCorpseConfig.PET_GRAVE_TICKS.get(); PlayerCorpseConfig.PET_GRAVE_TICKS.set(20L); boolean allein = false; if (eine) { var tag = save(cs.get(0)); tag.putLong("Died", l.getGameTime() - 30); cs.get(0).remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); var n = (PetCorpseEntity) EntityType.create(tag, l).orElseThrow(); l.addFreshEntity(n); n.tick(); var g = grave(l, o, 5); allein = n.isRemoved() && g != null && inGrave(l, g) == 1 && schrift(be(l, g)).equals("|Wolf||"); } PlayerCorpseConfig.PET_GRAVE_TICKS.set(alt);
            weg(l, o); check(h, p, gemerkt && eine && panzer && aussehen && allein, "tf Zaehmen gemerkt=" + gemerkt + ", nur der zahme Wolf bleibt liegen (wilder und Leere nicht)=" + eine + " (" + cs.size() + "), Panzer in der Leiche=" + panzer + ", sieht aus wie er=" + aussehen + ", Grab von selbst=" + allein); });
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 700) @PrefixGameTestTemplate(false)
    public static void tg_treuer_hund(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(205); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); fill(l, o.offset(-10, -1, -10), o.offset(10, -1, 10), bs(net.minecraft.world.level.block.Blocks.GRASS_BLOCK));
        var w = EntityType.WOLF.create(l); w.setPos(o.getX() + 7.5, o.getY(), o.getZ() + 5.5); w.tame(p); l.addFreshEntity(w); var sitz = EntityType.WOLF.create(l); sitz.setPos(o.getX() + 3.5, o.getY(), o.getZ() + 0.5); sitz.tame(p); sitz.setOrderedToSit(true); l.addFreshEntity(sitz);
        p.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 10)); h.runAfterDelay(40, () -> { p.hurt(l.damageSources().source(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL), 10000.0F); boolean tot = !p.isAlive(); p.setPos(o.getX() + 0.5, o.getY() + 60, o.getZ() + 0.5);
            h.runAfterDelay(160, () -> { var cs = l.getEntitiesOfClass(PlayerCorpseEntity.class, new AABB(o).inflate(8)); double ab = cs.isEmpty() ? 99 : w.distanceTo(cs.get(0)); boolean sitzt = w.isInSittingPose() && !w.isOrderedToSit(); boolean anderer = sitz.isOrderedToSit();
                var neu = at(h, o); w.setOwnerUUID(neu.getUUID()); neu.setPos(w.getX() + 3, w.getY(), w.getZ());
                h.runAfterDelay(20, () -> { boolean auf = !w.isInSittingPose() && !w.getPersistentData().contains("playercorpse_guards"); l.getServer().getPlayerList().remove(neu); weg(l, o); fill(l, o.offset(-10, -1, -10), o.offset(10, -1, 10), LUFT); check(h, p, tot && ab < 3.2 && sitzt && anderer && auf, "tg Hund: Spieler tot=" + tot + ", nach 8 s Abstand zur Leiche=" + ab + ", sitzt=" + sitzt + ", der sitzende Hund bleibt=" + anderer + "; Besitzer zurueck: steht auf=" + auf); }); }); });
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void th_inschrift_und_blumen(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(220); var p = at(h, o); var fremd = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); hand(p, Items.IRON_SHOVEL); var c = corpse(l, o); c.setOwner(p.getUUID(), "Pruefer"); graben(c, p, 100); BlockPos g = grave(l, o, 4); var e = be(l, g); var no = java.util.Optional.<String>empty();
        e.write(fremd, java.util.List.of(java.util.Optional.of("boese"), no, no, no)); boolean f1 = schrift(e).equals("|Pruefer||"); e.write(p, java.util.List.of(java.util.Optional.of("Hier ruht\u00a7k"), no, java.util.Optional.of("x".repeat(300)), no)); String nach = schrift(e); boolean gut = nach.startsWith("Hier ruht") && !nach.contains("\u00a7") && nach.split("\\|")[1].equals("Pruefer") && nach.split("\\|")[2].length() == 64;
        e.write(p, java.util.List.of(java.util.Optional.of("nochmal"), no, no, no)); boolean einmal = schrift(e).equals(nach); e.openInscription(fremd); e.write(fremd, java.util.List.of(java.util.Optional.of("boese"), no, no, no)); boolean f2 = schrift(e).equals(nach);
        var hit = new net.minecraft.world.phys.BlockHitResult(g.getCenter(), net.minecraft.core.Direction.UP, g, false); p.getInventory().setItem(p.getInventory().selected, new ItemStack(Items.POPPY, 5)); for (int i = 0; i < 4; i++) l.getBlockState(g).useItemOn(p.getMainHandItem(), l, p, InteractionHand.MAIN_HAND, hit); int blumen = e.getFlowers().size(), rest = p.getMainHandItem().getCount(); p.closeContainer();
        var tag = e.saveWithFullMetadata(l.registryAccess()); var neu = (com.playercorpse.block.entity.GraveMarkerBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(g, l.getBlockState(g), tag, l.registryAccess()); boolean laden = schrift(neu).equals(nach) && neu.getFlowers().size() == blumen; var up = e.getUpdateTag(l.registryAccess()); boolean geheim = !up.contains("Items") && up.contains("Inscription");
        l.destroyBlock(g, false); int bl = ground(l, o, Items.POPPY), di = ground(l, o, Items.DIAMOND); weg(l, o); l.getServer().getPlayerList().remove(fremd);
        check(h, p, f1 && gut && einmal && f2 && blumen == 3 && rest == 2 && laden && geheim && bl == 3 && di == 10, "th Fremder schreibt nicht=" + (f1 && f2) + ", Besitzer schreibt=" + gut + " (" + nach.length() + " Zeichen), nur einmal je Fenster=" + einmal + ", Blumen=" + blumen + "/Rest " + rest + ", nach Laden gleich=" + laden + ", Inhalt bleibt geheim=" + geheim + ", abgebaut: Blumen " + bl + ", Diamanten " + di);
    }

    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void ti_nichts_geht_verloren(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(235); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        // 1 andere Mod verbietet die Leiche: alles faellt genau einmal
        var pf = EntityType.HORSE.create(l); pf.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); pf.setTamed(true); pf.setOwnerUUID(p.getUUID()); pf.equipSaddle(new ItemStack(Items.SADDLE), null); l.addFreshEntity(pf);
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> nein = e -> { if (e.getEntity() instanceof PetCorpseEntity c && c.distanceToSqr(o.getCenter()) < 100) e.setCanceled(true); }; bus.addListener(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, nein);
        pf.hurt(l.damageSources().generic(), 1000.0F); bus.unregister(nein); int sattel = ground(l, o, Items.SADDLE); boolean verboten = sattel == 1 && l.getEntitiesOfClass(PetCorpseEntity.class, new AABB(o).inflate(6)).isEmpty(); pf.discard(); l.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(9)).forEach(Entity::discard);
        // 2 doMobLoot aus: der Wolfspanzer liegt in der Leiche
        var w = EntityType.WOLF.create(l); w.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); w.tame(p); w.setBodyArmorItem(new ItemStack(Items.WOLF_ARMOR)); l.addFreshEntity(w); var regel = l.getGameRules().getRule(GameRules.RULE_DOMOBLOOT); regel.set(false, l.getServer()); w.setHealth(1.0F); w.hurt(l.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC), 1000.0F); regel.set(true, l.getServer());
        var cs = l.getEntitiesOfClass(PetCorpseEntity.class, new AABB(o).inflate(6)); boolean panzer = cs.size() == 1 && cs.get(0).getBelongings().countItem(Items.WOLF_ARMOR) == 1; if (cs.isEmpty()) { weg(l, o); check(h, p, false, "ti keine Leiche"); return; } var c = cs.get(0); c.getBelongings().setItem(9, new ItemStack(Items.EMERALD, 7)); for (int i = 0; i < 3; i++) { c.tickCount++; c.tick(); }
        // 3 kaputtes Aussehen: Inhalt bleibt
        var tag = save(c); var nan = new net.minecraft.nbt.ListTag(); for (int i = 0; i < 3; i++) nan.add(net.minecraft.nbt.DoubleTag.valueOf(Double.NaN)); tag.getCompound("Pet").put("Pos", nan); int kaputt; try { kaputt = EntityType.create(tag, l).map(e -> ((PetCorpseEntity) e).getBelongings().countItem(Items.EMERALD)).orElse(-1); } catch (RuntimeException e) { kaputt = -2; }
        // 4 ins Leere gefallen: kommt zurueck
        c.setPos(c.getX(), l.getMinBuildHeight() - 70, c.getZ()); c.tickCount++; c.tick(); boolean leere = !c.isRemoved() && c.getY() > o.getY() - 2 && c.getBelongings().countItem(Items.EMERALD) == 7; String wo = String.format("%.1f", c.getY() - o.getY());
        // 5 Boden ganz weg: bleibt in der Luft
        boolean luft = false; if (!c.isRemoved()) { fill(l, o.offset(-10, -8, -10), o.offset(10, -1, 10), LUFT); c.setPos(c.getX(), l.getMinBuildHeight() - 70, c.getZ()); for (int i = 0; i < 40; i++) { c.tickCount++; c.tick(); } luft = !c.isRemoved() && Math.abs(c.getY() - o.getY()) < 2; boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); }
        // 6 Hand gewechselt kurz vor Schluss
        var k = corpse(l, o); hand(p, Items.IRON_SHOVEL); for (int i = 0; i < 58; i++) { if (i % 4 == 0) k.interact(p, InteractionHand.MAIN_HAND); k.tick(); } hand(p, Items.DIAMOND_PICKAXE); for (int i = 0; i < 8; i++) k.tick(); int schaden = p.getMainHandItem().getDamageValue(); boolean liegt = !k.isRemoved(); if (liegt) { hand(p, Items.IRON_SHOVEL); graben(k, p, 90); } boolean dann = k.isRemoved();
        weg(l, o); check(h, p, verboten && panzer && kaputt == 7 && leere && luft && schaden == 0 && liegt && dann, "ti Leiche verboten: Saettel am Boden=" + sattel + " (soll 1); ohne Beuteregel Panzer in der Leiche=" + panzer + "; kaputtes Aussehen: Smaragde=" + kaputt + " (soll 7); aus der Leere zurueck=" + leere + " (" + wo + "); ohne Boden in der Luft=" + luft + "; Hand gewechselt: Spitzhacke Schaden=" + schaden + ", kein Grab=" + liegt + ", danach geht es=" + dann);
    }
    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 700) @PrefixGameTestTemplate(false)
    public static void tj_hund_findet_anderen_platz(GameTestHelper h) {
        var l = h.getLevel(); BlockPos o = origin(h).above(250); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); fill(l, o.offset(-10, -1, -10), o.offset(10, -1, 10), bs(net.minecraft.world.level.block.Blocks.GRASS_BLOCK));
        var c = corpse(l, o); Vec3 m = c.getBoundingBox().getCenter(); BlockPos s = BlockPos.containing(m.x + 1.6, o.getY(), m.z); for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x != 0 || z != 0) l.setBlock(s.offset(x, 0, z), bs(net.minecraft.world.level.block.Blocks.COBBLESTONE_WALL), 3);
        var w = EntityType.WOLF.create(l); w.setPos(s.getX() + 5.5, o.getY(), s.getZ() + 0.5); w.tame(p); l.addFreshEntity(w); w.getPersistentData().putLong("playercorpse_guards", c.blockPosition().asLong()); w.getPersistentData().putString("playercorpse_guards_in", l.dimension().location().toString()); p.setPos(o.getX() + 0.5, o.getY() + 60, o.getZ() + 0.5);
        h.runAfterDelay(260, () -> { double ab = Math.sqrt(w.distanceToSqr(m)); boolean sitzt = w.isInSittingPose(); String wo = String.format("%.1f/%.1f", w.getX() - m.x, w.getZ() - m.z); w.discard(); weg(l, o); fill(l, o.offset(-10, -1, -10), o.offset(10, -1, 10), LUFT); check(h, p, sitzt && ab < 2.4, "tj Hund, naechster Platz ummauert: sitzt=" + sitzt + ", Abstand=" + String.format("%.2f", ab) + " bei " + wo); });
    }

    @GameTest(templateNamespace = "playercorpse", template = "empty", timeoutTicks = 400) @PrefixGameTestTemplate(false)
    public static void tk_verschleppt(GameTestHelper h) {
        // So bringt The Crooked Crawler eine Leiche in seinen Bau: gleicher Inhalt, andere Welt, anderer Ort
        var l = h.getLevel(); BlockPos o = origin(h).above(265); var p = at(h, o); boden(l, o, net.minecraft.world.level.block.Blocks.GRASS_BLOCK); fill(l, o.offset(-6, -1, -6), o.offset(6, -1, 6), bs(net.minecraft.world.level.block.Blocks.GRASS_BLOCK));
        var unten = l.getServer().getLevel(Level.NETHER); BlockPos u = new BlockPos(4008, 100, 4008); unten.setChunkForced(u.getX() >> 4, u.getZ() >> 4, true); fill(unten, u.offset(-5, -2, -5), u.offset(5, 6, 5), LUFT); fill(unten, u.offset(-5, -1, -5), u.offset(5, -1, 5), bs(net.minecraft.world.level.block.Blocks.STONE));
        var c = corpse(l, o); c.setOwner(p.getUUID(), "Pruefer"); c.tick(); PlayerCorpseCorpseTracker.setActiveCorpse(p, l, c); boolean vorher = active(p) && c.getBodyPose() != null;
        var t = new CompoundTag(); c.saveWithoutId(t); var pos = new net.minecraft.nbt.ListTag(); for (double v : new double[]{u.getX() + 0.5, u.getY() + 0.05, u.getZ() + 0.5}) pos.add(net.minecraft.nbt.DoubleTag.valueOf(v)); t.put("Pos", pos);
        var n = PlayerCorpseEntities.PLAYER_CORPSE.get().create(unten); n.load(t); c.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION); unten.addDuringTeleport(n);
        h.runAfterDelay(60, () -> { n.tick(); var pose = n.getBodyPose(); double ab = pose == null ? -1 : pose.restingPlace().distanceTo(n.position()), weg = n.position().distanceTo(Vec3.atBottomCenterOf(u)); boolean pfeil = active(p); int inhalt = n.getInventory().countItem(Items.DIAMOND);
            PlayerCorpseCorpseTracker.stopTracking(unten, n); boolean aus = !active(p); n.discard(); unten.setChunkForced(u.getX() >> 4, u.getZ() >> 4, false); weg(l, o); check(h, p, vorher && ab >= 0 && ab < 1.0 && weg < 3.0 && pfeil && aus && inhalt == 10, "tk verschleppt: vorher Pfeil und Haltung=" + vorher + ", gezeichnet " + String.format("%.1f", ab) + " Bloecke neben der Leiche, Leiche " + String.format("%.1f", weg) + " neben dem Ablageplatz, Diamanten=" + inhalt + ", Pfeil bleibt=" + pfeil + ", nach dem Oeffnen aus=" + aus); });
    }

    static CompoundTag save(Entity e) { var t = new CompoundTag(); e.save(t); return t; }
    static PlayerCorpseEntity load(CompoundTag t, ServerLevel l) { return (PlayerCorpseEntity) EntityType.create(t, l).orElseThrow(); }

    static ServerPlayer mock(ServerLevel level) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "pruefung"), false);
        var sp = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var con = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(con);
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(con);
        level.getServer().getPlayerList().placeNewPlayer(con, sp, cookie);
        return sp;
    }
}
