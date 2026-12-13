package com.dmzlivingworld.gametest;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.entity.LWEntities;
import com.dmzlivingworld.world.ClearWantedWish;
import com.dmzlivingworld.world.FighterRevivalWish;
import com.dmzlivingworld.world.FighterWishIntegration;
import com.dragonminez.common.wish.DragonWishRegistry;
import com.dragonminez.common.wish.Wish;
import com.dragonminez.common.wish.wishes.ReviveWish;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Release-gate smoke suite: the mod loads on a live GameTestServer, every
 * registered entity type constructs, the ambient fighter joins a world, and
 * the merged revive wish (issue #2) retires DMZ's native one idempotently.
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

    /** Every dmzlivingworld entity type constructs on a live server level. */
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
        helper.succeed();
    }
}
