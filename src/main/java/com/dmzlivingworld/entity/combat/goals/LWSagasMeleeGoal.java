package com.dmzlivingworld.entity.combat.goals;

import com.dmzlivingworld.entity.combat.LivingWorldSagasEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * The saga fighter's melee leg: melee only while the brain allows it and the
 * body is not stunned, with the sagas' attack cadence (Kid Buu swings every
 * 2.5 seconds at 8.0 attack speed). A named class rather than the inline
 * anonymous goal so the javac synthetic-constructor parameter naming of the
 * parent stays out of the picture (CI compile, 2026-12-18).
 */
public class LWSagasMeleeGoal extends MeleeAttackGoal {
    private final LivingWorldSagasEntity fighter;

    public LWSagasMeleeGoal(LivingWorldSagasEntity fighter, double speed) {
        super(fighter, speed, false);
        this.fighter = fighter;
    }

    @Override
    public boolean canUse() {
        return fighter.isMeleeAllowed() && !fighter.isStunned() && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return fighter.isMeleeAllowed() && !fighter.isStunned() && super.canContinueToUse();
    }

    @Override
    protected int getAttackInterval() {
        double attackSpeed = this.mob.getAttributeValue(Attributes.ATTACK_SPEED);

        if (attackSpeed <= 0) return 20;

        //Si tiene 4.0, golpea cada 5 ticks. Si tiene 8.0 (Kid Buu), golpea cada 2.5 ticks.
        return (int) Math.max(2, 20.0D / attackSpeed);
    }
}
