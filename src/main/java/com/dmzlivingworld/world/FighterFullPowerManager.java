package com.dmzlivingworld.world;

import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.entity.combat.LivingWorldSagasEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;

/**
 * Friend-requested cinematic full-power display.
 *
 * This is a temporary full-power display. Its transformation or awakening stats never become permanent.
 */
public final class FighterFullPowerManager {
    private static final String START = "LWFullPowerStart";
    private static final String UNTIL = "LWFullPowerUntil";
    private static final String FORM_REQUESTED = "LWFullPowerFormRequested";
    private static final long DURATION = 400L;
    private FighterFullPowerManager() {}

    public static boolean isActive(AmbientFighterEntity fighter) {
        return fighter != null && fighter.getPersistentData().getLong(UNTIL) > fighter.level().getGameTime();
    }

    public static boolean request(ServerPlayer player, AmbientFighterEntity fighter) {
        if (player == null || fighter == null || fighter.level().isClientSide || WorldMenaceManager.isWorldMenace(fighter)) return false;
        int relationship = fighter.isRememberedFor(player) ? fighter.getMemoryRelationship() : 0;
        if (relationship < 35) {
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.full_power.requires_friendship"), false);
            return false;
        }
        if (fighter.isDefeated() || fighter.isCaptive() || fighter.isRecovering() || fighter.isSanctionedMatchParticipant()
                || fighter.getTarget() != null || fighter.isKaiokenActive() || fighter.isAwakening() || fighter.isRacialFormActive()) {
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.full_power.unavailable", fighter.getFighterName()), false);
            return false;
        }
        boolean hasRacialForm = fighter.canUseRacialFormNow();
        boolean hasUnusedAwakening = !fighter.isAwakened()
                && fighter.getRank() != com.dmzlivingworld.entity.FighterRank.ROOKIE;
        if (!hasRacialForm && !hasUnusedAwakening) {
            String responseKey = switch (fighter.getPersonality()) {
                case HEROIC -> "heroic";
                case CALM -> "calm";
                case PROUD -> "proud";
                case AGGRESSIVE -> "aggressive";
                case CAUTIOUS -> "cautious";
            };
            fighter.speakKey("dialogue.full_power.no_stronger_form." + responseKey, 90);
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.full_power.no_stronger_form"), false);
            return false;
        }

        FighterAmbientActivityManager.cancel(fighter);
        FighterNpcSocialManager.cancelFor(fighter);
        if (fighter.isMeditating() || fighter.isPreparingMeditation()) fighter.stopMeditation(false);
        fighter.setSocialLifeActivity(false);
        fighter.getNavigation().stop();
        fighter.setTarget(null);
        fighter.setAggressive(false);
        fighter.setFlying(false);
        fighter.setSprinting(false);
        fighter.setPose(Pose.STANDING);
        fighter.setAmbientPose(0);
        fighter.setLocomotionMode(LivingWorldSagasEntity.LocomotionMode.IDLE);

        long now = fighter.level().getGameTime();
        fighter.getPersistentData().putLong(START, now);
        fighter.getPersistentData().putLong(UNTIL, now + DURATION);
        fighter.getPersistentData().putBoolean(FORM_REQUESTED, false);
        fighter.getPersistentData().putBoolean(AmbientFighterEntity.TEMPORARY_AWAKENING, true);
        if (!fighter.beginAwakening()) {
            clearMarkers(fighter);
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.full_power.no_stronger_form"), false);
            return false;
        }
        fighter.setKiCharge(true);
        fighter.flareAura((int) DURATION);
        player.displayClientMessage(Component.translatable("dmzlivingworld.message.full_power.started", fighter.getFighterName()), false);
        return true;
    }

    /** Returns true while this voluntary display owns ordinary AI for the tick. */
    public static boolean tick(AmbientFighterEntity fighter) {
        if (fighter == null || fighter.level().isClientSide) return false;
        var data = fighter.getPersistentData();
        long until = data.getLong(UNTIL);
        if (until <= 0L) return false;
        long now = fighter.level().getGameTime();

        // Combat temporarily outranks the cinematic AI, but not the player's full-power order.
        // Move the expiry forward by one tick for every combat tick, preserving the exact amount
        // of showcase time that remained when the target was acquired. Normal combat AI owns the
        // fighter meanwhile and the racial-form lifecycle sees this state as active, so it cannot
        // calm down and revert in the middle of the fight.
        if (fighter.getTarget() != null && fighter.getTarget().isAlive()) {
            data.putLong(UNTIL, Math.max(now + 1L, until + 1L));
            fighter.setKiCharge(false);
            return false;
        }

        if (now >= until) {
            fighter.setKiCharge(false);
            fighter.suppressActivityAura();
            fighter.setAmbientPose(0);
            fighter.setPose(Pose.STANDING);
            fighter.setLocomotionMode(LivingWorldSagasEntity.LocomotionMode.IDLE);
            clearMarkers(fighter);
            return false;
        }

        fighter.getNavigation().stop();
        fighter.setTarget(null);
        fighter.setAggressive(false);
        fighter.setFlying(false);
        fighter.setSprinting(false);
        fighter.setPose(Pose.STANDING);
        fighter.setAmbientPose(0);
        fighter.setLocomotionMode(LivingWorldSagasEntity.LocomotionMode.IDLE);

        return true;
    }

    private static void clearMarkers(AmbientFighterEntity fighter) {
        fighter.getPersistentData().remove(START);
        fighter.getPersistentData().remove(UNTIL);
        fighter.getPersistentData().remove(FORM_REQUESTED);
        fighter.finishFullPowerState();
    }
}
