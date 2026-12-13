package com.dmzlivingworld.gametest;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.entity.LWEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Release-gate smoke suite: the mod loads on a live GameTestServer, every
 * registered entity type constructs, and the ambient fighter joins a world.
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
}
