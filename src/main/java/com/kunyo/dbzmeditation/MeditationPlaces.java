package com.kunyo.dbzmeditation;

import com.dragonminez.server.world.structure.helper.DMZStructures;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Blessed meditation places (issue #6, parity phase P2): the four worlds and
 * Kami's Lookout, reimplemented on DMZ's own structure registry - no
 * Sparking code. The Lookout check mirrors their design: horizontal radius
 * 32 about the structure's centre (the bounding-box centre of the 106x106
 * footprint) and standing at or above Popo's platform, which sits 48 below
 * the template top, less their 4-block slack - so y >= top - 52.
 */
public final class MeditationPlaces {

    private MeditationPlaces() {
    }

    /** Other World, Sacred Kai Planet, Beerus' planet, Sacred World U10. */
    public static final Set<String> BLESSED_WORLDS = Set.of(
            "dragonminez:otherworld",
            "dragonminez:sacredkaiplanet",
            "dmzsparking:beerus_planet",
            "dmzsparking:sacred_world_u10");

    /** Radius 32 about the centre, at or above platform - 4 (top - 52). */
    public static boolean onLookout(double dx, double dz, double y, double topY) {
        return dx * dx + dz * dz <= 1024.0D && y >= topY - 52.0D;
    }

    /** The reward factor: 1.0 off-place, 1 + percent/100 on one. */
    public static double factor(int percent) {
        return 1.0D + Math.max(0, percent) / 100.0D;
    }

    /** The live factor for a meditating player (config percent + place). */
    public static double factorFor(ServerPlayer player) {
        int percent = MeditationConfig.SERVER.placeBonusPercent.get();
        if (percent <= 0) {
            return 1.0D;
        }
        ServerLevel level = (ServerLevel) player.level();
        String worldId = level.dimension().location().toString();
        if (BLESSED_WORLDS.contains(worldId)) {
            return factor(percent);
        }
        if (!"minecraft:overworld".equals(worldId)) {
            return 1.0D;
        }
        return onLookoutAt(player, level) ? factor(percent) : 1.0D;
    }

    private static boolean onLookoutAt(ServerPlayer player, ServerLevel level) {
        try {
            StructureStart start = level.structureManager()
                    .getStructureWithPieceAt(player.blockPosition(), DMZStructures.KAMILOOKOUT);
            if (start == null || !start.isValid()) {
                return false;
            }
            BoundingBox box = start.getBoundingBox();
            double centreX = (box.minX() + box.maxX() + 1) / 2.0D;
            double centreZ = (box.minZ() + box.maxZ() + 1) / 2.0D;
            return onLookout(player.getX() - centreX, player.getZ() - centreZ,
                    player.getY(), box.maxY() + 1.0D);
        } catch (RuntimeException e) {
            // Structure state can be mid-reload; no bonus beats a crash.
            return false;
        }
    }
}
