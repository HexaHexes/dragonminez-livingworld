package com.dmzlivingworld.gametest;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.entity.LWEntities;
import com.dmzlivingworld.network.LWWishScreenPacket;
import com.dmzlivingworld.network.LWWishTargetsPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket;
import com.dmzlivingworld.quest.LWProgressObjective;
import com.dmzlivingworld.quest.LWQuestBridge;
import com.dmzlivingworld.training.LWTrialRules;
import com.dmzlivingworld.wish.LWWishRules;
import com.dmzlivingworld.world.ClearWantedWish;
import com.dmzlivingworld.world.FighterRevivalWish;
import com.dmzlivingworld.world.FighterWishIntegration;
import com.dragonminez.common.network.C2S.GrantWishC2S;
import com.dragonminez.common.quest.Quest;
import com.dragonminez.common.quest.QuestRegistry;
import com.dragonminez.common.util.types.items.GenericItemDTO;
import com.dragonminez.common.wish.DragonWishRegistry;
import com.dragonminez.common.wish.Wish;
import com.dragonminez.common.wish.wishes.AttributePointsWish;
import com.dragonminez.common.wish.wishes.AttributesWish;
import com.dragonminez.common.wish.wishes.ChangeDifficultyWish;
import com.dragonminez.common.wish.wishes.CommandWish;
import com.dragonminez.common.wish.wishes.ItemListWish;
import com.dragonminez.common.wish.wishes.ItemWish;
import com.dragonminez.common.wish.wishes.MultiItemWish;
import com.dragonminez.common.wish.wishes.PassiveResetWish;
import com.dragonminez.common.wish.wishes.ReCustomizeWish;
import com.dragonminez.common.wish.wishes.RelocateStatsWish;
import com.dragonminez.common.wish.wishes.ResetStoryWish;
import com.dragonminez.common.wish.wishes.ReviveWish;
import com.dragonminez.common.wish.wishes.SkillWish;
import com.dragonminez.common.wish.wishes.TPSWish;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Release-gate smoke suite: the mod loads on a live GameTestServer, every
 * registered entity type constructs, the ambient fighter joins a world, and
 * the merged revive wish (issue #2) retires DMZ's native one idempotently, and
 * the faction-request quest records (issue #15 Q2) install into the world and
 * load through DragonMineZ's real quest parser, and the wish-layer merge
 * (issue #17 W1) survives interleaved Sparking re-ensures without losing or
 * duplicating entries while DMZ's packet decoder round-trips the pick model,
 * and the wish screen's snapshot and action packets (issue #17 W2) survive
 * their own codecs, including the null-field fallbacks.
 *
 * <p>Keep the {@code expectedTests} count in {@code build.gradle} in sync
 * with the number of {@code @GameTest} methods here, or the harness fails
 * the run.</p>
 */
@GameTestHolder(LivingWorldMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LivingWorldGameTests {

    private LivingWorldGameTests() {
    }

    @GameTest(template = "empty")
    public static void mod_loads(final GameTestHelper helper) {
        helper.succeed();
    }

    /** Every livingworld entity type constructs on a live server level. */
    @GameTest(template = "empty")
    public static void entity_types_construct(final GameTestHelper helper) {
        final List<String> broken = new ArrayList<>();
        int checked = 0;
        for (final var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            final ResourceLocation id = entry.getKey().location();
            if (!LivingWorldMod.MOD_ID.equals(id.getNamespace())) {
                continue;
            }
            try {
                final Entity entity = entry.getValue().create(helper.getLevel());
                if (entity == null) {
                    broken.add(id + ": create() returned null");
                } else {
                    checked++;
                }
            } catch (final RuntimeException | Error e) {
                broken.add(id + ": " + e);
            }
        }
        helper.assertTrue(checked > 0,
                "no " + LivingWorldMod.MOD_ID + " entity types registered");
        helper.assertTrue(broken.isEmpty(), String.join("; ", broken));
        helper.succeed();
    }

    /** The ambient fighter joins a live world and is alive afterwards. */
    @GameTest(template = "empty")
    public static void ambient_fighter_joins_world(final GameTestHelper helper) {
        final Entity entity = LWEntities.AMBIENT_FIGHTER.get().create(helper.getLevel());
        helper.assertTrue(entity != null, "ambient fighter type could not create an entity");
        helper.assertTrue(helper.getLevel().addFreshEntity(entity),
                "ambient fighter refused to join the level");
        helper.assertTrue(entity.isAlive(), "ambient fighter did not survive the join");
        helper.succeed();
    }

    /**
     * The merged revive wish (issue #2): DMZ's native revive wish retires,
     * LW's single choice wish lands exactly once per list, and a repeated
     * sync neither duplicates entries nor resurrects the native one.
     */
    @GameTest(template = "empty")
    public static void revive_wish_merge_is_idempotent(final GameTestHelper helper) {
        final MinecraftServer server = helper.getLevel().getServer();
        final List<Wish> shenron = new ArrayList<>();
        shenron.add(new ReviveWish("name", "desc", 3));
        final Map<String, List<Wish>> seeded = new LinkedHashMap<>();
        seeded.put("shenron", shenron);
        seeded.put("porunga", new ArrayList<>());
        DragonWishRegistry.setServerWishes(seeded);
        FighterWishIntegration.refresh(server);
        FighterWishIntegration.refresh(server);
        final Map<String, List<Wish>> after = DragonWishRegistry.getServerWishes();
        for (final String dragon : List.of("shenron", "porunga")) {
            final List<Wish> list = after.get(dragon);
            helper.assertTrue(list != null, "wish list missing: " + dragon);
            final long nativeRevive = list.stream()
                    .filter(w -> w instanceof ReviveWish).count();
            final long choice = list.stream()
                    .filter(w -> w instanceof FighterRevivalWish).count();
            final long clear = list.stream()
                    .filter(w -> w instanceof ClearWantedWish).count();
            helper.assertTrue(nativeRevive == 0,
                    dragon + ": native revive wish not retired: " + nativeRevive);
            helper.assertTrue(choice == 1,
                    dragon + ": choice wish count " + choice + " after two syncs");
            helper.assertTrue(clear == 1,
                    dragon + ": clear-wanted count " + clear + " after two syncs");
        }
        // The potential token wish (issue #17 W5) rides Shenron's list only,
        // injected once across the interleaved refreshes.
        final List<Wish> shenronAfter = after.get("shenron");
        final long potential = shenronAfter.stream()
                .filter(w -> "livingworld.wish.potential.name".equals(w.getName()))
                .count();
        helper.assertTrue(potential == 1,
                "potential token wish count " + potential + " after two syncs");
        final List<Wish> porunga = after.get("porunga");
        helper.assertTrue(porunga.stream().noneMatch(
                        w -> "livingworld.wish.potential.name".equals(w.getName())),
                "porunga must not carry the potential token wish");
        helper.succeed();
    }

    /**
     * Issue #15 Q2: the faction-request archetypes install into the world and
     * load through DragonMineZ's real quest parser - required fields, the inert
     * objective and the manual-start lock all survive the engine's load.
     */
    @GameTest(template = "empty")
    public static void lw_quest_bridge_records_load(final GameTestHelper helper) {
        final MinecraftServer server = helper.getLevel().getServer();
        LWQuestBridge.install(server);
        QuestRegistry.loadAll(server);
        for (final String key : List.of("lw_provisions", "lw_materials",
                "lw_war_stockpile", "lw_reparations", "lw_patrol")) {
            final Quest quest = QuestRegistry.getQuest(key);
            helper.assertTrue(quest != null,
                    "quest record missing from engine registry: " + key);
            helper.assertTrue(quest.hasPrerequisites(),
                    key + ": manual-start lock missing");
            helper.assertTrue(quest.getObjectives().size() == 1,
                    key + ": expected one inert objective, got " + quest.getObjectives().size());
            final var objective = quest.getObjectives().get(0);
            helper.assertTrue(!objective.isPlaceholder(),
                    key + ": objective must be registered, not a placeholder");
            helper.assertTrue(LWProgressObjective.TYPE_KEY.equals(objective.getTypeKey()),
                    key + ": unexpected objective type " + objective.getTypeKey());
            helper.assertTrue(objective.getRequired() == 100,
                    key + ": record must sit on the percent scale, got " + objective.getRequired());
        }
        helper.succeed();
    }

    /**
     * Builds one wish of each of the fourteen DMZ native types (in table order)
     * so the test also pins the type strings the rules table is keyed by.
     */
    private static List<Wish> nativeWishes() {
        return List.of(new AttributesWish("lw native", "native", 1),
                new AttributePointsWish("lw native", "native", 1),
                new TPSWish("lw native", "native", 1),
                new SkillWish("lw native", "native", "fly", 1),
                new ItemListWish("lw native", "native", new ArrayList<GenericItemDTO>()),
                new ItemWish("lw native", "native", "minecraft:stone", 1),
                new MultiItemWish("lw native", "native",
                        new ArrayList<Tuple<String, Integer>>()),
                new PassiveResetWish("lw native", "native"),
                new ReCustomizeWish("lw native", "native"),
                new RelocateStatsWish("lw native", "native"),
                new ChangeDifficultyWish("lw native", "native"),
                new ResetStoryWish("lw native", "native"),
                new ReviveWish("lw native revive", "native", 3),
                new CommandWish("lw native", "native", "say x"));
    }

    /** Sparking's three injectors' entries for a dragon (shenron 4, porunga 2). */
    private static List<Wish> sparkingWishes(String dragon) {
        List<Wish> out = new ArrayList<>();
        boolean shenron = "shenron".equals(dragon);
        boolean porunga = "porunga".equals(dragon);
        if (shenron) {
            out.add(new ItemWish("lw sparking potential", "sparking",
                    "dmzsparking:potential_wish", 1));
            out.add(new CommandWish("lw sparking companion create", "sparking", "say create"));
        }
        if (shenron || porunga) {
            out.add(new CommandWish("lw sparking companion separate", "sparking",
                    "say separate"));
            out.add(new CommandWish("lw sparking restore planet", "sparking", "say planet"));
        }
        return out;
    }

    /**
     * Sparking's re-ensure pipeline is idempotent: after every command it re-reads
     * the registry and re-adds its own entries only when missing. This models one
     * read-modify-write pass of that pipeline for the interleave.
     */
    private static void simulateSparkingReensure() {
        final Map<String, List<Wish>> rebuilt = new LinkedHashMap<>();
        DragonWishRegistry.getServerWishes().forEach((dragon, wishes) -> {
            final List<Wish> copy = new ArrayList<>(wishes);
            for (Wish entry : sparkingWishes(dragon)) {
                boolean present = copy.stream()
                        .anyMatch(w -> w.getName().equals(entry.getName())
                                && w.getType().equals(entry.getType()));
                if (!present) copy.add(entry);
            }
            rebuilt.put(dragon, copy);
        });
        DragonWishRegistry.setServerWishes(rebuilt);
    }

    /**
     * Issue #17 W1: the merge contract (plan finding 4) - after LW's
     * {@link FighterWishIntegration} rebuild, interleaved with Sparking's
     * re-ensure, the registry holds exactly LW's wishes plus the DMZ native and
     * Sparking entries: the native revive retires, LW's revive choice and
     * clear-wanted land once per supported dragon (Sparking's reviveListed
     * check), nothing is lost and nothing is duplicated.
     */
    @GameTest(template = "empty")
    public static void wish_merge_registry_invariant(final GameTestHelper helper) {
        final MinecraftServer server = helper.getLevel().getServer();
        final Map<String, List<Wish>> registry = new LinkedHashMap<>();
        final Map<String, List<Wish>> seeded = new LinkedHashMap<>();
        for (final String dragon : List.of("shenron", "shenlong", "porunga",
                "porunga_daima")) {
            final List<Wish> wishes = new ArrayList<>(nativeWishes());
            wishes.addAll(sparkingWishes(dragon));
            seeded.put(dragon, wishes);
            registry.put(dragon, new ArrayList<>(wishes));
        }
        // The corpus pins each constructed native's type against the rules table.
        final List<String> nativeTypes = seeded.get("shenron").stream()
                .limit(LWWishRules.DMZ_TYPES.size())
                .map(Wish::getType).toList();
        helper.assertTrue(nativeTypes.equals(LWWishRules.DMZ_TYPES),
                "DMZ wish classes disagree with the rules table: " + nativeTypes);
        DragonWishRegistry.setServerWishes(registry);
        FighterWishIntegration.refresh(server);
        simulateSparkingReensure();
        FighterWishIntegration.refresh(server);
        final Map<String, List<Wish>> after = DragonWishRegistry.getServerWishes();
        for (final Map.Entry<String, List<Wish>> dragonEntry : seeded.entrySet()) {
            final String dragon = dragonEntry.getKey();
            final List<Wish> list = after.get(dragon);
            helper.assertTrue(list != null, "wish list missing: " + dragon);
            final boolean supported = List.of("shenron", "shenlong", "porunga")
                    .contains(dragon);
            final long nativeRevive = list.stream()
                    .filter(w -> w instanceof ReviveWish).count();
            final long choice = list.stream()
                    .filter(w -> w instanceof FighterRevivalWish).count();
            final long clear = list.stream()
                    .filter(w -> w instanceof ClearWantedWish).count();
            helper.assertTrue(nativeRevive == 0,
                    dragon + ": native revive wish not retired: " + nativeRevive);
            helper.assertTrue(choice == (supported ? 1 : 0),
                    dragon + ": choice wish count " + choice);
            helper.assertTrue(clear == (supported ? 1 : 0),
                    dragon + ": clear-wanted count " + clear);
            if (supported) {
                helper.assertTrue(choice == 1,
                        dragon + ": no listed revive, Sparking's connect() would refuse");
            }
            // Every seeded entry except the retired native revive survives, exactly once.
            for (final Wish entry : dragonEntry.getValue()) {
                if (entry instanceof ReviveWish) continue;
                final long found = list.stream().filter(w -> w == entry).count();
                helper.assertTrue(found == 1,
                        dragon + ": '" + entry.getName() + "' found " + found + " times");
            }
            // No stray type ids: everything is a DMZ type or an LW wish type.
            final long stray = list.stream()
                    .filter(w -> !LWWishRules.DMZ_TYPES.contains(w.getType())
                            && !LWWishRules.LW_WISH_TYPES.contains(w.getType()))
                    .count();
            helper.assertTrue(stray == 0, dragon + ": " + stray + " wishes with unknown type ids");
            // Expected size: natives minus the retired revive, plus Sparking's
            // and LW's - and the potential token wish rides Shenron only (W5).
            final int expectedSize = LWWishRules.DMZ_TYPES.size() - 1
                    + sparkingWishes(dragon).size() + (supported ? 2 : 0)
                    + ("shenron".equals(dragon) ? 1 : 0);
            helper.assertTrue(list.size() == expectedSize,
                    dragon + ": list holds " + list.size() + ", expected " + expectedSize);
        }
        helper.succeed();
    }

    /**
     * Issue #17 W1 (Sparking's packet corpus): the pick model's output feeds
     * DragonMineZ's {@code GrantWishC2S} constructor, and the encoder/decoder
     * round-trip reproduces the exact bytes, so the W2 screen can submit
     * through DMZ's packet unchanged.
     */
    @GameTest(template = "empty")
    public static void wish_pick_packet_roundtrips(final GameTestHelper helper) {
        final UUID a = new UUID(1L, 1L);
        final UUID b = new UUID(2L, 2L);
        final UUID c = new UUID(3L, 3L);
        final LWWishRules.Picks life = LWWishRules.Picks.of(3,
                List.of(new LWWishRules.Spec(true, 0), new LWWishRules.Spec(true, 3),
                        new LWWishRules.Spec(true, 1)));
        life.setTargets(List.of(a, b, c));
        life.add(0);
        life.add(1);
        life.add(2);
        helper.assertTrue(life.confirmPressed() == LWWishRules.Step.PICKER
                        && life.pickerSlot() == 1,
                "first revive slot does not open the target choice");
        life.togglePick(b);
        life.togglePick(a);
        helper.assertTrue(life.confirmPressed() == LWWishRules.Step.PICKER
                        && life.pickerSlot() == 2,
                "second revive slot does not open the target choice");
        life.togglePick(a);
        life.togglePick(c);
        helper.assertTrue(life.confirmPressed() == LWWishRules.Step.READY,
                "all targets chosen but not ready");
        final List<Integer> indices = life.indices();
        final List<List<UUID>> targets = life.targets();
        helper.assertTrue(indices.equals(List.of(0, 1, 2)), "indices: " + indices);
        helper.assertTrue(targets.equals(List.of(List.of(), List.of(b, a), List.of(c))),
                "targets: " + targets);
        final byte[] ours = encode(new GrantWishC2S(77, "porunga",
                new ArrayList<>(indices), new ArrayList<>(targets)));
        final byte[] direct = encode(new GrantWishC2S(77, "porunga",
                new ArrayList<>(List.of(0, 1, 2)),
                new ArrayList<>(List.of(List.of(), List.of(b, a), List.of(c)))));
        helper.assertTrue(java.util.Arrays.equals(ours, direct),
                "the pick model's packet bytes differ from DMZ's constructor");
        final FriendlyByteBuf reader = new FriendlyByteBuf(Unpooled.wrappedBuffer(ours));
        final GrantWishC2S back = GrantWishC2S.decode(reader);
        helper.assertTrue(java.util.Arrays.equals(encode(back), ours),
                "DMZ's decoder does not read the packet back unchanged");
        helper.succeed();
    }

    /** The wish screen's snapshot packet survives its codec (issue #17 W3). */
    @GameTest(template = "empty")
    public static void wish_screen_snapshot_roundtrip(final GameTestHelper helper) {
        final List<LWWishScreenPacket.Entry> entries = List.of(
                new LWWishScreenPacket.Entry(0, "attributes",
                        Component.literal("Power"), Component.literal("Power"),
                        Component.literal("Affects only you"), true, 0, false),
                new LWWishScreenPacket.Entry(1, "resetstory",
                        Component.literal("Reset the story"), Component.literal("Story"),
                        Component.literal("Cannot be undone"), false, 0, true));
        final LWWishScreenPacket screen = new LWWishScreenPacket(true, 77, "shenron",
                1, 0.5D, entries);
        final LWWishScreenPacket back = LWWishScreenPacket.decode(
                new FriendlyByteBuf(Unpooled.wrappedBuffer(encodeScreen(screen))));
        helper.assertTrue(back.open() && back.dragonEntityId() == 77,
                "the dragon entity id did not survive the round trip");
        helper.assertTrue("shenron".equals(back.dragonType()) && back.maxWishes() == 1,
                "the screen header did not survive the round trip");
        helper.assertTrue(Double.compare(back.storyFactor(), 0.5D) == 0,
                "the story factor did not survive the round trip");
        final LWWishScreenPacket.Entry first = back.entries().get(0);
        final LWWishScreenPacket.Entry second = back.entries().get(1);
        helper.assertTrue(back.entries().size() == 2, "the entry count changed");
        helper.assertTrue(first.index() == 0 && "attributes".equals(first.type())
                && first.repeatable(), "the first entry did not survive");
        helper.assertTrue(first.maxTargets() == 0 && !first.needsConfirm(),
                "the first entry's pick rules did not survive");
        helper.assertTrue(second.index() == 1 && "resetstory".equals(second.type()),
                "the second entry did not survive");
        helper.assertTrue(!second.repeatable() && second.needsConfirm(),
                "the second entry's pick rules did not survive");
        helper.assertTrue("Power".equals(first.label().getString())
                && "Cannot be undone".equals(second.marks().getString()),
                "the labels did not survive");
        helper.succeed();
    }

    /** The revive-target roster survives its codec (issue #17 W3). */
    @GameTest(template = "empty")
    public static void wish_targets_roundtrip(final GameTestHelper helper) {
        final UUID a = new UUID(6L, 6L);
        final UUID b = new UUID(7L, 7L);
        final LWWishTargetsPacket packet = new LWWishTargetsPacket(List.of(
                new LWWishTargetsPacket.Entry(a, "Goku"),
                new LWWishTargetsPacket.Entry(b, "Vegeta")));
        final LWWishTargetsPacket back = LWWishTargetsPacket.decode(
                new FriendlyByteBuf(Unpooled.wrappedBuffer(encodeTargets(packet))));
        helper.assertTrue(back.targets().size() == 2,
                "the target count did not survive the round trip");
        helper.assertTrue(a.equals(back.targets().get(0).id())
                && "Goku".equals(back.targets().get(0).name()),
                "the first target did not survive the round trip");
        helper.assertTrue(b.equals(back.targets().get(1).id())
                && "Vegeta".equals(back.targets().get(1).name()),
                "the second target did not survive the round trip");
        helper.succeed();
    }

    /** The wish screen's pick model drives DMZ's real grant packet (issue #17 W3). */
    @GameTest(template = "empty")
    public static void wish_screen_pick_grant(final GameTestHelper helper) {
        final LWWishRules.Picks picks = LWWishRules.Picks.of(1, List.of(
                new LWWishRules.Spec(true, 0), new LWWishRules.Spec(true, 1)));
        helper.assertTrue(picks.locked(1),
                "a target wish with no targets must be locked");
        picks.setTargets(List.of(new UUID(8L, 8L)));
        helper.assertTrue(!picks.locked(1),
                "a target wish with a roster must unlock");
        picks.add(0);
        helper.assertTrue(picks.confirmPressed() == LWWishRules.Step.READY,
                "a single wish without targets should be ready at once");
        final GrantWishC2S ours = new GrantWishC2S(77, "shenron",
                new ArrayList<>(picks.indices()), new ArrayList<>(picks.targets()));
        final GrantWishC2S direct = new GrantWishC2S(77, "shenron",
                new ArrayList<>(List.of(0)), new ArrayList<>(List.of(List.of())));
        helper.assertTrue(java.util.Arrays.equals(encode(ours), encode(direct)),
                "the pick model's grant bytes differ from DMZ's constructor");
        helper.succeed();
    }

    /** The trial menu's snapshot survives its codec (issue #16 T7b). */
    @GameTest(template = "empty")
    public static void trial_menu_roundtrip(final GameTestHelper helper) {
        final UUID token = new UUID(9L, 9L);
        final List<LWTrialMenuPacket.Req> reqs = List.of(
                new LWTrialMenuPacket.Req(true, Component.literal("req.created")),
                new LWTrialMenuPacket.Req(false, Component.literal("Be Saiyan.")));
        final List<LWTrialMenuPacket.Row> rows = List.of(
                new LWTrialMenuPacket.Row(LWTrialRules.Kind.BEAST.ordinal(), 0,
                        Component.literal("Beast Unleashed"), LWTrialMenuPacket.Row.READY,
                        reqs),
                new LWTrialMenuPacket.Row(LWTrialRules.Kind.CELL_NAMEK.ordinal(), 2,
                        Component.literal("Namekian Sample"),
                        LWTrialMenuPacket.Row.LOCKED, List.of()));
        final LWTrialMenuPacket menu = new LWTrialMenuPacket(true, token,
                Component.literal("refused"), 42, "gohan", rows);
        final LWTrialMenuPacket back = LWTrialMenuPacket.decode(
                new FriendlyByteBuf(Unpooled.wrappedBuffer(encodeTrialMenu(menu))));
        helper.assertTrue(back.open() && token.equals(back.token()),
                "the trial header did not survive the round trip");
        helper.assertTrue(back.teacherEntityId() == 42
                && "gohan".equals(back.teacher()),
                "the teacher did not survive the round trip");
        helper.assertTrue("refused".equals(back.notice().getString()),
                "the notice did not survive the round trip");
        helper.assertTrue(back.rows().size() == 2, "the row count changed");
        helper.assertTrue(back.rows().get(0).kind() == LWTrialRules.Kind.BEAST.ordinal()
                && back.rows().get(0).stage() == 0
                && back.rows().get(0).status() == LWTrialMenuPacket.Row.READY,
                "the first trial row did not survive");
        helper.assertTrue(back.rows().get(1).stage() == 2
                && back.rows().get(1).status() == LWTrialMenuPacket.Row.LOCKED,
                "the staged row did not survive");
        helper.assertTrue(back.rows().get(0).reqs().size() == 2
                && !back.rows().get(0).reqs().get(1).met()
                && "Be Saiyan.".equals(back.rows().get(0).reqs().get(1).text().getString()),
                "the requirement lines did not survive");
        helper.succeed();
    }

    /** Every trial roster body resolves to a registered DMZ entity (issue #16 T7c). */
    @GameTest(template = "empty")
    public static void trial_roster_resolves(final GameTestHelper helper) {
        final List<LWTrialRules.Kind> boutKinds = List.of(LWTrialRules.Kind.BEAST,
                LWTrialRules.Kind.POTENTIAL, LWTrialRules.Kind.XFACTOR3,
                LWTrialRules.Kind.XFACTOR4, LWTrialRules.Kind.SSJ5,
                LWTrialRules.Kind.BLADE);
        final List<EntityType<?>> bodies = List.of(
                com.dragonminez.common.init.MainEntities.SAGA_GOHAN_END_ULTIMATE.get(),
                com.dragonminez.common.init.MainEntities.SAGA_GOKU_GT_SSJ4.get(),
                com.dragonminez.common.init.MainEntities.SAGA_BROLY_LSSJ.get(),
                com.dragonminez.common.init.MainEntities.SAGA_SHIN.get(),
                com.dragonminez.common.init.MainEntities.SAGA_MAJUUB.get(),
                com.dragonminez.common.init.MainEntities.SAGA_PICCOLO_KAMI.get(),
                com.dragonminez.common.init.MainEntities.SAGA_FREEZER_SECOND.get(),
                com.dragonminez.common.init.MainEntities.SAGA_FREEZER_FP.get(),
                com.dragonminez.common.init.MainEntities.SAGA_A17.get(),
                com.dragonminez.common.init.MainEntities.SAGA_A19.get(),
                com.dragonminez.common.init.MainEntities.SAGA_CELL_PERFECT.get());
        helper.assertTrue(bodies.stream().allMatch(type -> type != null),
                "a roster body is not registered");
        // The six bout kinds all resolve through the rules' roster contract.
        helper.assertTrue(boutKinds.stream().allMatch(kind ->
                        LWTrialRules.family(kind) == LWTrialRules.Family.EDGE
                                || LWTrialRules.family(kind) == LWTrialRules.Family.BLADE),
                "a bout kind lost its family");
        helper.assertTrue(
                LWTrialRules.edgePassed(LWTrialRules.Kind.BEAST, 15, 6)
                        && !LWTrialRules.edgePassed(LWTrialRules.Kind.SSJ5, 15, 6),
                "the bout thresholds drifted");
        helper.succeed();
    }

    private static byte[] encodeTrialMenu(final LWTrialMenuPacket packet) {
        final FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LWTrialMenuPacket.encode(packet, buf);
            return java.util.Arrays.copyOf(buf.array(), buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    private static byte[] encodeScreen(final LWWishScreenPacket packet) {
        final FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LWWishScreenPacket.encode(packet, buf);
            return java.util.Arrays.copyOf(buf.array(), buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    private static byte[] encodeTargets(final LWWishTargetsPacket packet) {
        final FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LWWishTargetsPacket.encode(packet, buf);
            return java.util.Arrays.copyOf(buf.array(), buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    private static byte[] encode(final GrantWishC2S packet) {
        final FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            GrantWishC2S.encode(packet, buf);
            return java.util.Arrays.copyOf(buf.array(), buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
