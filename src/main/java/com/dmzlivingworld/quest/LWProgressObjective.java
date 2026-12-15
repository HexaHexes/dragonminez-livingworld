package com.dmzlivingworld.quest;

import com.dragonminez.common.quest.QuestObjective;

/**
 * Issue #15 Q2 - the engine-native objective behind Living World's
 * faction-request quest records. Registered with DragonMineZ through
 * {@link com.dragonminez.common.quest.QuestObjectiveRegistry} as a CUSTOM type
 * (not a placeholder), so the engine validates, syncs and renders it like any
 * built-in objective.
 *
 * <p>Inert by design: {@link #checkProgress} never advances on its own because
 * Living World's request flow owns progress and completion - it writes
 * per-player progress through {@code PlayerQuestData} directly.</p>
 */
public final class LWProgressObjective extends QuestObjective {

    public static final String TYPE_KEY = "LW_PROGRESS";

    public LWProgressObjective(int required) {
        super(TYPE_KEY, required);
    }

    /** Never advances on its own; LW's request lifecycle drives the record. */
    @Override
    public boolean checkProgress(Object... args) {
        return false;
    }
}
