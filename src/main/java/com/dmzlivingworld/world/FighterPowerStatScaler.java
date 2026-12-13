package com.dmzlivingworld.world;

import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;

/** Converts the fighter's canonical effective stat budget into its real combat attributes. */
public final class FighterPowerStatScaler {
    public static final String EFFECTIVE_STATS = "LWEffectiveStats";
    private static final String STABLE_MAX_HEALTH = "LWStableMaxHealth";

    private FighterPowerStatScaler() {}

    public static double effectiveStatBudget(AmbientFighterEntity fighter) {
        double stored = fighter.getLegacyData().getDouble(EFFECTIVE_STATS);
        if (Double.isFinite(stored) && stored > 0.0D) return stored;
        double migrated = BattlePowerFormula.effectiveFromBattlePower(fighter.getPermanentBattlePower());
        fighter.getLegacyData().putDouble(EFFECTIVE_STATS, migrated);
        return migrated;
    }

    public static void setEffectiveStatBudget(AmbientFighterEntity fighter, double effective) {
        double safe = Math.max(1.0D, Double.isFinite(effective) ? effective : 1.0D);
        fighter.getLegacyData().putDouble(EFFECTIVE_STATS, safe);
    }

    /** Lowest budget that keeps every configurable archetype at 20 HP and at least 1 in each attack/defense stat. */
    public static double minimumEffectiveBudget() {
        double minimumShare = java.util.stream.DoubleStream.of(
                LivingWorldConfig.BRAWLER_MELEE_SHARE.get(), LivingWorldConfig.BRAWLER_DEFENSE_SHARE.get(), LivingWorldConfig.BRAWLER_KI_SHARE.get(),
                LivingWorldConfig.MARTIAL_ARTIST_MELEE_SHARE.get(), LivingWorldConfig.MARTIAL_ARTIST_DEFENSE_SHARE.get(), LivingWorldConfig.MARTIAL_ARTIST_KI_SHARE.get(),
                LivingWorldConfig.SPEED_FIGHTER_MELEE_SHARE.get(), LivingWorldConfig.SPEED_FIGHTER_DEFENSE_SHARE.get(), LivingWorldConfig.SPEED_FIGHTER_KI_SHARE.get(),
                LivingWorldConfig.GUARDIAN_MELEE_SHARE.get(), LivingWorldConfig.GUARDIAN_DEFENSE_SHARE.get(), LivingWorldConfig.GUARDIAN_KI_SHARE.get(),
                LivingWorldConfig.KI_SPECIALIST_MELEE_SHARE.get(), LivingWorldConfig.KI_SPECIALIST_DEFENSE_SHARE.get(), LivingWorldConfig.KI_SPECIALIST_KI_SHARE.get())
                .filter(value -> Double.isFinite(value) && value > 0.0D)
                .min().orElse(1.0D);
        return Math.max(23.0D, 1.0D / minimumShare);
    }

    public static double baseHealth(AmbientFighterEntity fighter, double livedMultiplier) {
        double lived = Math.min(1.22D, 1.0D + (Math.max(1.0D, livedMultiplier) - 1.0D) * 0.55D);
        // HP is intentionally doubled by the Living World archetype model. Keep the stable
        // value only as a temporary-form safeguard; never let an old transformed maximum leak
        // into the normal base profile, otherwise a fighter can retain tens of thousands of HP
        // while melee/ki/defense have already returned to their ordinary shares.
        double calculated = 20.0D + healthShare(fighter) * effectiveStatBudget(fighter) * 2.0D * lived;
        fighter.getLegacyData().putDouble(STABLE_MAX_HEALTH, calculated);
        return calculated;
    }

    /** A temporary powered state may raise max HP, but exhaustion must never take it away. */
    public static void preserveCurrentMaxHealth(AmbientFighterEntity fighter) {
        if (fighter == null) return;
        double current = fighter.getMaxHealth();
        if (Double.isFinite(current) && current > fighter.getLegacyData().getDouble(STABLE_MAX_HEALTH))
            fighter.getLegacyData().putDouble(STABLE_MAX_HEALTH, current);
    }

    public static double baseAttack(AmbientFighterEntity fighter, double livedMultiplier) {
        return Math.max(1.0D, meleeShare(fighter) * effectiveStatBudget(fighter)
                * Math.max(1.0D, livedMultiplier));
    }

    public static double baseDefense(AmbientFighterEntity fighter) {
        double lived = Math.max(1.0D, FighterBattleGrowthManager.combatMultiplier(fighter));
        return Math.max(1.0D, defenseShare(fighter) * effectiveStatBudget(fighter) * lived
                * FighterPassiveSkillManager.healthMultiplier(fighter));
    }

    public static float baseKi(AmbientFighterEntity fighter, float ignoredHistoricalKi) {
        return (float)Math.max(1.0D, kiShare(fighter) * effectiveStatBudget(fighter));
    }

    public static double transformedBattlePower(AmbientFighterEntity fighter, double meleeMultiplier,
                                                 double defenseMultiplier, double vitalityMultiplier,
                                                 double kiMultiplier) {
        double effective = effectiveStatBudget(fighter);
        double post = effective * (meleeShare(fighter) * meleeMultiplier
                + defenseShare(fighter) * defenseMultiplier + kiShare(fighter) * kiMultiplier
                + healthShare(fighter) * vitalityMultiplier);
        double ratio = post / Math.max(1.0D, effective);
        return battlePowerForStats(fighter, effective) * Math.pow(Math.max(0.0D, ratio), 1.2D);
    }

    public static double currentTotalStats(AmbientFighterEntity fighter) {
        if (fighter == null) return 1.0D;
        double overhaul = BattlePowerFormula.totalStatsForMob(fighter);
        if (overhaul > 0.0D) return overhaul;
        // Base DMZ's mob totalStats uses half of max HP, not the full HP value.
        return Math.max(1.0D, fighter.getMaxHealth() * 0.5D
                + fighter.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
                + fighter.getDefenseStat() + fighter.getKiBlastDamage());
    }

    public static double battlePowerForStats(AmbientFighterEntity fighter, double totalStats) {
        double overhaul = BattlePowerFormula.battlePowerForMob(fighter);
        if (overhaul > 0.0D) return overhaul;
        return BattlePowerFormula.battlePower(totalStats);
    }

    /** BP of a freshly distributed budget, before lived/passive/form modifiers are applied. */
    public static double battlePowerForEffectiveBudget(AmbientFighterEntity fighter, double effective) {
        // The rolled effective budget already is reference * the rank's selected percentage.
        // Archetype shares decide only how that budget becomes combat stats; feeding their sum
        // back into BP made identical era rolls display different power and let Overhaul's Ki
        // Sense disagree with the Living World menu.
        double safe = Math.max(1.0D, effective);
        if (!BattlePowerFormula.overhaulInstalled()) {
            // Project the distributed attributes back to the same totalStats definition
            // without counting the doubled HP allocation twice.
            double projectedTotal = 10.0D + safe * (meleeShare(fighter) + defenseShare(fighter)
                    + kiShare(fighter) + healthShare(fighter));
            return BattlePowerFormula.battlePower(projectedTotal);
        }
        return battlePowerForStats(fighter, safe);
    }

    /**
     * Changes the canonical budget by the relative BP change. This is deliberately not a direct
     * inverse of displayed BP: NPC archetypes distribute only part of effective, so directly
     * inverting an unchanged displayed BP would repeatedly discard that undistributed part.
     */
    public static double effectiveForPowerChange(AmbientFighterEntity fighter, double oldBattlePower,
                                                  double newBattlePower) {
        double current = effectiveStatBudget(fighter);
        double oldSafe = Math.max(1.0D, oldBattlePower);
        double newSafe = Math.max(1.0D, newBattlePower);
        if (Math.abs(newSafe - oldSafe) < 0.5D) return current;
        double ratio = newSafe / oldSafe;
        return Math.max(1.0D, current * Math.pow(ratio, 1.0D / BattlePowerFormula.exponent()));
    }

    public static double effectiveFromBattlePower(AmbientFighterEntity fighter, double battlePower) {
        return BattlePowerFormula.effectiveFromBattlePower(Math.max(1.0D, battlePower));
    }

    private static double meleeShare(AmbientFighterEntity fighter) {
        return switch (fighter.getArchetype()) {
            case BRAWLER -> LivingWorldConfig.BRAWLER_MELEE_SHARE.get();
            case MARTIAL_ARTIST -> LivingWorldConfig.MARTIAL_ARTIST_MELEE_SHARE.get();
            case SPEEDSTER -> LivingWorldConfig.SPEED_FIGHTER_MELEE_SHARE.get();
            case GUARDIAN -> LivingWorldConfig.GUARDIAN_MELEE_SHARE.get();
            case KI_SPECIALIST -> LivingWorldConfig.KI_SPECIALIST_MELEE_SHARE.get();
        };
    }

    private static double defenseShare(AmbientFighterEntity fighter) {
        return switch (fighter.getArchetype()) {
            case BRAWLER -> LivingWorldConfig.BRAWLER_DEFENSE_SHARE.get();
            case MARTIAL_ARTIST -> LivingWorldConfig.MARTIAL_ARTIST_DEFENSE_SHARE.get();
            case SPEEDSTER -> LivingWorldConfig.SPEED_FIGHTER_DEFENSE_SHARE.get();
            case GUARDIAN -> LivingWorldConfig.GUARDIAN_DEFENSE_SHARE.get();
            case KI_SPECIALIST -> LivingWorldConfig.KI_SPECIALIST_DEFENSE_SHARE.get();
        };
    }

    private static double kiShare(AmbientFighterEntity fighter) {
        return switch (fighter.getArchetype()) {
            case BRAWLER -> LivingWorldConfig.BRAWLER_KI_SHARE.get();
            case MARTIAL_ARTIST -> LivingWorldConfig.MARTIAL_ARTIST_KI_SHARE.get();
            case SPEEDSTER -> LivingWorldConfig.SPEED_FIGHTER_KI_SHARE.get();
            case GUARDIAN -> LivingWorldConfig.GUARDIAN_KI_SHARE.get();
            case KI_SPECIALIST -> LivingWorldConfig.KI_SPECIALIST_KI_SHARE.get();
        };
    }

    private static double healthShare(AmbientFighterEntity fighter) {
        return switch (fighter.getArchetype()) {
            case BRAWLER -> LivingWorldConfig.BRAWLER_HEALTH_SHARE.get();
            case MARTIAL_ARTIST -> LivingWorldConfig.MARTIAL_ARTIST_HEALTH_SHARE.get();
            case SPEEDSTER -> LivingWorldConfig.SPEED_FIGHTER_HEALTH_SHARE.get();
            case GUARDIAN -> LivingWorldConfig.GUARDIAN_HEALTH_SHARE.get();
            case KI_SPECIALIST -> LivingWorldConfig.KI_SPECIALIST_HEALTH_SHARE.get();
        };
    }
}
