package com.dmzlivingworld.training;

import com.dmzlivingworld.config.LivingWorldConfig;
import com.kunyo.dbzmeditation.DMZTrainingBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Issue #16 T3 - Living World's time chamber parity. DragonMine Z grants every
 * active form its native passive mastery rate everywhere; the parity target
 * (Sparking's chamber) added {@code baseRate * 9} more every 100 ticks while a
 * player stood in {@code dragonminez:time_chamber} - a 10x total in-chamber
 * rate. Sparking's own implementation is dead code in the pinned build (its
 * {@code TimeChamber.tick} compiles to an empty method and nothing references
 * the class), so Living World's accrual is the only chamber multiplier in the
 * pack and no stand-down mixin is needed.
 *
 * <p>The accrual rides the absorbed meditation per-player tick - see
 * {@code DBZMeditation.onPlayerTick} - so the census stays at zero new tick
 * handlers (#3). Gating and math are pure functions covered by unit tests.
 */
public final class LWTrainingBridge {

    /** The chamber dimension DragonMine Z's TimeChamber portal leads to. */
    public static final ResourceLocation CHAMBER_ID =
        ResourceLocation.fromNamespaceAndPath("dragonminez", "time_chamber");

    /** Chamber mastery accrues on the same 100-tick (5 second) cadence Sparking used. */
    static final int INTERVAL = 100;

    private LWTrainingBridge() {}

    /**
     * Per-player chamber accrual, folded into the existing meditation tick
     * cadence. Grants {@code nativeRate * (multiplier - 1)} on top of DragonMine
     * Z's everywhere-native base rate, so the configured multiplier is the
     * total in-chamber rate.
     */
    public static void tickChamber(ServerPlayer player) {
        if (player == null) return;
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingChamberEnabled()) return;
        if (!accrualDue(player.level().dimension().location(), player.tickCount, CHAMBER_ID, INTERVAL)) return;

        double extra = chamberExtraGain(
            DMZTrainingBridge.passiveMasteryRate(player),
            LivingWorldConfig.lwTrainingChamberMultiplier()
        );
        if (extra <= 0.0) return;
        DMZTrainingBridge.gainBaseActiveFormMastery(player, extra);
        DMZTrainingBridge.sync(player);
    }

    /** True when the player stands in the chamber and the interval aligns. */
    static boolean accrualDue(
        ResourceLocation dimensionId,
        int tickCount,
        ResourceLocation chamberId,
        int interval
    ) {
        return interval > 0 && tickCount % interval == 0 && chamberId.equals(dimensionId);
    }

    /**
     * The extra mastery the chamber grants beyond DragonMine Z's native 1x
     * rate: {@code rate * (multiplier - 1)}, so multiplier 10.0 is the 9x
     * chamber bonus at Sparking's parity value.
     */
    static double chamberExtraGain(double nativeRate, double multiplier) {
        if (!(nativeRate > 0.0) || !(multiplier > 1.0)) return 0.0;
        double extra = nativeRate * (multiplier - 1.0);
        return Double.isFinite(extra) ? extra : 0.0;
    }
}
