package com.dmzlivingworld.item;

import com.dmzlivingworld.client.LWLang;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ProgressionSyncS2C;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The potential token (issue #17 W5): granted by the Shenron potential wish,
 * spent by hand once the bearer's potential-unleashed mastery reaches 25 -
 * the Orange Piccolo unlock on the T7 form-trial surface. Sparking's
 * {@code PotentialWishItem} + {@code MasterTrials.orange} re-implemented on
 * Living World's surface; the token waits because the mastery gate may not be
 * met when the wish is spent.
 */
public class LWPotentialTokenItem extends Item {
    /** The mastery the form asks for before the token can be spent. */
    public static final int POTENTIAL_MASTERY = 25;
    /** The granted skill level - godforms 2 is the Orange Piccolo tier. */
    public static final int GODFORMS_ORANGE = 2;
    private static final String SKILL = "godforms";
    private static final String GATE_SKILL = "potentialunleashed";

    public LWPotentialTokenItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player,
            InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (player instanceof ServerPlayer server) {
            StatsData data = data(server);
            if (data == null || data.getSkills() == null) {
                return InteractionResultHolder.fail(stack);
            }
            if (data.getSkills().getSkillLevel(SKILL) >= GODFORMS_ORANGE) {
                server.displayClientMessage(LWLang.text("potential.already")
                        .copy().withStyle(ChatFormatting.GRAY), false);
                return InteractionResultHolder.fail(stack);
            }
            if (data.getSkills().getSkillLevel(GATE_SKILL) < POTENTIAL_MASTERY) {
                server.displayClientMessage(LWLang.text("potential.not_ready",
                                POTENTIAL_MASTERY).copy()
                        .withStyle(ChatFormatting.RED), false);
                return InteractionResultHolder.fail(stack);
            }
            if (data.getSkills().getMaxSkillLevel(SKILL) < GODFORMS_ORANGE) {
                data.getSkills().registerDefaultSkill(SKILL, GODFORMS_ORANGE);
            }
            data.getSkills().setSkillLevel(SKILL, GODFORMS_ORANGE);
            NetworkHandler.sendToTrackingEntityAndSelf(
                    new ProgressionSyncS2C(server), server);
            NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(server), server);
            level.playSound(null, server.blockPosition(),
                    SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 1.0F);
            server.displayClientMessage(LWLang.text("potential.unlocked"), false);
            stack.shrink(1);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip,
            net.minecraft.world.item.TooltipFlag flag) {
        tooltip.add(LWLang.text("potential.token.hint")
                .copy().withStyle(ChatFormatting.GOLD));
    }

    private static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }
}
