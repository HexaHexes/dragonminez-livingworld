package com.dmzlivingworld.item;

import com.dmzlivingworld.LivingWorldMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Living World's own items (issue #17 W5). The potential token is the Shenron
 * wish's payoff: the wish grants the token, and the token carries the Orange
 * Piccolo unlock until its bearer's potential-unleashed mastery is ready.
 */
public final class LWItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, LivingWorldMod.MOD_ID);

    public static final RegistryObject<Item> POTENTIAL_TOKEN =
            ITEMS.register("potential_token",
                    () -> new LWPotentialTokenItem(new Item.Properties()
                            .stacksTo(1)
                            .fireResistant()
                            .rarity(Rarity.EPIC)));

    private LWItems() {}
}
