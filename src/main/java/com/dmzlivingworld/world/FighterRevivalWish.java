package com.dmzlivingworld.world;

import com.dmzlivingworld.compat.LivingWorldRevival;
import com.dragonminez.common.wish.Wish;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * A server-authoritative DMZ wish. The UUID is validated again when granted.
 * Mode CHOICE is the merged flow (issue #2): the grant mints a kept credit in
 * Sparking's economy and opens the one offer list serving both populations;
 * the ONE/ALL_* modes keep the direct revive path for collective wishes.
 */
public final class FighterRevivalWish extends Wish {
    private String recordId;
    private String mode;
    private String list;

    public FighterRevivalWish(String name, String description, UUID recordId, String mode) {
        this(name, description, recordId, mode, "shenron");
    }

    public FighterRevivalWish(String name, String description, UUID recordId, String mode,
            String list) {
        super(name, description, "dmzlivingworld_revive_fighter");
        this.recordId = recordId == null ? "" : recordId.toString();
        this.mode = mode == null ? "ONE" : mode;
        this.list = list == null ? "shenron" : list;
    }

    @Override
    public void grant(ServerPlayer player) {
        if ("CHOICE".equals(mode)) {
            LivingWorldRevival.creditAndOffer(player, list);
            return;
        }
        UUID id = null;
        try {
            if (recordId != null && !recordId.isBlank()) {
                id = UUID.fromString(recordId);
            }
        } catch (IllegalArgumentException ignored) {
            // legacy entries carry no id - the mode decides the scope
        }
        FighterAfterlifeManager.revive(player, id, mode);
    }
}
