package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dragonminez.common.init.MainSounds;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ResourceSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.stats.character.Cooldowns;
import com.dragonminez.common.util.ITTeleportHelper;
import com.dragonminez.server.events.players.combat.DashHandler;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Lets a player use Dragon Mine Z's learned Instant Transmission to reach a familiar remembered fighter. */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FighterInstantTransmissionManager {
    private static final int MENU_SKILL_LEVEL = 5;
    private static final int CROSS_DIMENSION_SKILL_LEVEL = 10;
    private static final int KI_FAMILIAR_RELATIONSHIP = 5;
    // Server-thread guard: one remembered identity may only be materialized once at a time.
    private static final Set<String> MATERIALIZING = new HashSet<>();
    private static final Map<String, PendingTravel> PENDING_TRAVELS = new HashMap<>();
    private static final Map<String, PendingReconciliation> PENDING_RECONCILIATIONS = new HashMap<>();
    private static final int CHUNK_ENTITY_LOAD_GRACE_TICKS = 4;
    private record PendingTravel(UUID playerId, UUID recordId, int attempts, long retryAt) {}
    private record PendingReconciliation(UUID playerId, UUID recordId, int ticksLeft) {}

    private FighterInstantTransmissionManager() {}

    /** Live remembered-profile status. Remembered People profiles refresh this while open. */
    public static String menuStatus(ServerPlayer player) {
        if (player == null) return "Unavailable";
        StatsData data = player.getCapability(StatsCapability.INSTANCE).orElse(null);
        if (data == null) return "Unavailable";
        int skillLevel = data.getSkills().getSkillLevel("instant_transmission");
        if (skillLevel < MENU_SKILL_LEVEL) return "Locked • requires stronger Instant Transmission";
        if (!player.isCreative() && !player.isSpectator() && data.getCooldowns().hasCooldown(Cooldowns.TELEPORT_CD))
            return "Cooldown active • recovering";
        return "READY";
    }


    public static void travel(ServerPlayer player, UUID recordId) {
        if (player == null || recordId == null) return;
        StatsData data = player.getCapability(StatsCapability.INSTANCE).orElse(null);
        if (data == null) return;
        int skillLevel = data.getSkills().getSkillLevel("instant_transmission");
        if (skillLevel < MENU_SKILL_LEVEL) {
            message(player, "skill_too_weak");
            return;
        }
        // IT is an explicit attempt to sense a real remembered person. Advance their coarse
        // off-screen life first so the lock uses the current simulated whereabouts, not stale last-seen data.
        FighterMemoryManager.tickPersistentLives(player, player.getServer().overworld().getGameTime());
        CompoundTag remembered = FighterMemoryManager.rememberedRecord(player, recordId);
        if (remembered.isEmpty()) {
            message(player, "memory_too_weak");
            return;
        }
        if (remembered.contains("Profile", Tag.TAG_COMPOUND)) {
            CompoundTag profile = remembered.getCompound("Profile");
            if (profile.getBoolean(WorldMenaceManager.HEROBRINE_TAG) || profile.getBoolean(RedRibbonExperimentManager.TAG)) {
                message(player, "invalid_destination");
                return;
            }
        }
        if (FighterLegacyWorldData.get(player.serverLevel()).isDeadRecord(recordId)) {
            message(player, "no_signal");
            return;
        }

        CompoundTag signalRecord = FighterMemoryManager.internalSignalRecord(player, recordId);
        AmbientFighterEntity target = findLoadedIdentity(player, recordId, signalRecord);
        if (!knowsKiSignature(remembered)) {
            if (target != null && target.isAlive()) {
                message(player, "learn_ki_spend_time");
            } else {
                message(player, "learn_ki");
            }
            return;
        }

        boolean targetLoaded = target != null && target.isAlive() && !target.isCaptive();
        String recordedDimension = signalRecord.getString("LifeDimension");
        boolean sameDimension = targetLoaded
                ? target.level().dimension().equals(player.level().dimension())
                : recordedDimension.isBlank() || recordedDimension.equals(player.level().dimension().location().toString());
        if (!sameDimension && skillLevel < CROSS_DIMENSION_SKILL_LEVEL) {
            message(player, "cross_dimension_too_weak");
            return;
        }

        boolean bypassCosts = player.isCreative() || player.isSpectator();
        if (!bypassCosts && data.getCooldowns().hasCooldown(Cooldowns.TELEPORT_CD)) {
            message(player, "cooldown");
            return;
        }

        double distance = 0.0D;
        if (sameDimension) {
            if (targetLoaded) distance = player.position().distanceTo(target.position());
            else if (signalRecord.contains("LifeX") && signalRecord.contains("LifeZ")) {
                double dx = signalRecord.getInt("LifeX") + 0.5D - player.getX();
                double dy = (signalRecord.contains("LifeY") ? signalRecord.getInt("LifeY") : player.getY()) - player.getY();
                double dz = signalRecord.getInt("LifeZ") + 0.5D - player.getZ();
                distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            } else {
                message(player, "cannot_sense_now");
                return;
            }

        } else if (!targetLoaded) {
            // Cross-dimension travel is supported when the fighter is physically present in that
            // dimension. Living World never force-loads another dimension just to create a target.
            message(player, "unstable_cross_dimension");
            return;
        }

        int estimatedKiCost = (DashHandler.getFlyDashKiCost() * 5) + ITTeleportHelper.extraKiCostForDistance(distance);
        if (!bypassCosts && data.getResources().getCurrentEnergy() < estimatedKiCost) {
            message(player, "not_enough_ki");
            return;
        }

        // A remembered fighter can be abstract/off-screen when the player deliberately locks on.
        // Materialize that SAME recorded identity at its simulated life location for the IT action.
        if (!targetLoaded) {
            target = tryMaterializeNearbySignal(player, recordId, signalRecord);
            targetLoaded = target != null && target.isAlive() && !target.isCaptive();
            if (!targetLoaded) {
                if (!PENDING_TRAVELS.containsKey(pendingKey(player.getUUID(), recordId)))
                    message(player, "cannot_sense_now");
                return;
            }
            sameDimension = target.level().dimension().equals(player.level().dimension());
            distance = sameDimension ? player.position().distanceTo(target.position()) : 0.0D;
        }

        int kiCost = (DashHandler.getFlyDashKiCost() * 5) + ITTeleportHelper.extraKiCostForDistance(distance);
        if (!bypassCosts) {
            if (data.getResources().getCurrentEnergy() < kiCost) {
                message(player, "not_enough_ki");
                return;
            }
            data.getResources().removeEnergy(kiCost);
            NetworkHandler.sendToTrackingEntityAndSelf(new ResourceSyncS2C(player), player);
            ITTeleportHelper.applyTeleportCooldown(player, data);
        }

        ServerLevel targetLevel = (ServerLevel) target.level();
        BlockPos center = target.blockPosition();
        BlockPos safePos = ITTeleportHelper.findSafeTeleportPos(targetLevel, center);
        if (player.isVehicle()) player.stopRiding();
        double dX = center.getX() - safePos.getX();
        double dZ = center.getZ() - safePos.getZ();
        float yaw = (float)(Math.atan2(dZ, dX) * (180D / Math.PI)) - 90.0F;
        player.teleportTo(targetLevel, safePos.getX() + 0.5D, safePos.getY(), safePos.getZ() + 0.5D, yaw, player.getXRot());
        player.playNotifySound(MainSounds.TP.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    private static boolean knowsKiSignature(net.minecraft.nbt.CompoundTag remembered) {
        if (remembered == null || remembered.isEmpty()) return false;
        return remembered.getInt("Encounters") >= 1
                || remembered.getInt("Relationship") >= KI_FAMILIAR_RELATIONSHIP
                || remembered.getInt("BattlesVsPlayer") > 0
                || remembered.getBoolean("Rescued");
    }

    private static AmbientFighterEntity tryMaterializeNearbySignal(ServerPlayer player, UUID recordId,
                                                                   CompoundTag record) {
        if (record == null || record.isEmpty() || !record.contains("Profile")
                || !record.contains("LifeX") || !record.contains("LifeZ")) return null;
        String dimension = record.getString("LifeDimension");
        // Cross-dimension IT still requires the target to be physically present; this explicit
        // materialization path currently targets the player's active supported dimension.
        if (!dimension.isBlank() && !dimension.equals(player.level().dimension().location().toString())) return null;
        BlockPos life = new BlockPos(record.getInt("LifeX"),
                record.contains("LifeY") ? record.getInt("LifeY") : player.blockPosition().getY(),
                record.getInt("LifeZ"));

        // The destination chunk may contain the real persistent fighter. Loading it can deserialize
        // that entity immediately, so ALWAYS re-check the remembered identity before materializing.
        // Without this second lookup, IT could spawn a memory copy beside the just-loaded original.
        ServerLevel level = player.serverLevel();
        level.getChunkAt(life);
        AmbientFighterEntity restored = findLoadedIdentity(player, recordId, record);
        if (restored != null) return restored;

        // A persistent entity can cross a chunk edge between the last whereabouts write and the
        // chunk becoming unloaded. For this explicit IT action only, probe the eight adjacent
        // chunks as a bounded recovery ring, then re-check exact/stable identity. No chunk ticket
        // is retained and ordinary ambient simulation still never force-loads remote areas.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            level.getChunkAt(life.offset(dx * 16, 0, dz * 16));
        }
        restored = findLoadedIdentity(player, recordId, record);
        if (restored != null) return restored;

        // Chunk IO and entity registration do not finish atomically. Creating a remembered copy in
        // this same tick races the genuine persistent entity that the chunk is still restoring.
        // Wait a few real server ticks and resolve the stable identity again before materializing.
        String pendingKey = pendingKey(player.getUUID(), recordId);
        PENDING_TRAVELS.putIfAbsent(pendingKey, new PendingTravel(player.getUUID(), recordId, 0,
                player.getServer().overworld().getGameTime() + 1L));
        return null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long now = event.getServer().overworld().getGameTime();
        Iterator<Map.Entry<String, PendingTravel>> iterator = PENDING_TRAVELS.entrySet().iterator();
        List<PendingTravel> ready = new ArrayList<>();
        while (iterator.hasNext()) {
            Map.Entry<String, PendingTravel> entry = iterator.next();
            if (entry.getValue().retryAt() <= now) {
                ready.add(entry.getValue());
                iterator.remove();
            }
        }
        for (PendingTravel pending : ready) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(pending.playerId());
            if (player == null) continue;
            CompoundTag record = FighterMemoryManager.internalSignalRecord(player, pending.recordId());
            if (record.isEmpty()) continue;
            AmbientFighterEntity restored = findLoadedIdentity(player, pending.recordId(), record);
            if (restored != null) {
                travel(player, pending.recordId());
                continue;
            }
            if (pending.attempts() + 1 < CHUNK_ENTITY_LOAD_GRACE_TICKS) {
                PENDING_TRAVELS.put(pendingKey(pending.playerId(), pending.recordId()),
                        new PendingTravel(pending.playerId(), pending.recordId(), pending.attempts() + 1, now + 1L));
                continue;
            }
            AmbientFighterEntity materialized = materializeSignalNow(player, pending.recordId(), record);
            if (materialized == null) message(player, "cannot_sense_now");
            else travel(player, pending.recordId());
        }

        // Keep repairing the identity for two seconds after explicit materialization. This is not
        // another teleport: it solely catches an unusually late chunk entity and removes whichever
        // instance is no longer the canonical remembered person.
        Iterator<Map.Entry<String, PendingReconciliation>> reconciliations =
                PENDING_RECONCILIATIONS.entrySet().iterator();
        while (reconciliations.hasNext()) {
            Map.Entry<String, PendingReconciliation> entry = reconciliations.next();
            PendingReconciliation pending = entry.getValue();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(pending.playerId());
            if (player != null) {
                CompoundTag record = FighterMemoryManager.internalSignalRecord(player, pending.recordId());
                if (!record.isEmpty()) findLoadedIdentity(player, pending.recordId(), record);
            }
            if (player == null || pending.ticksLeft() <= 1) reconciliations.remove();
            else entry.setValue(new PendingReconciliation(pending.playerId(), pending.recordId(),
                    pending.ticksLeft() - 1));
        }
    }

    private static AmbientFighterEntity materializeSignalNow(ServerPlayer player, UUID recordId, CompoundTag record) {
        if (record == null || record.isEmpty() || !record.contains("Profile")
                || !record.contains("LifeX") || !record.contains("LifeZ")) return null;
        String dimension = record.getString("LifeDimension");
        if (!dimension.isBlank() && !dimension.equals(player.level().dimension().location().toString())) return null;
        BlockPos life = new BlockPos(record.getInt("LifeX"),
                record.contains("LifeY") ? record.getInt("LifeY") : player.blockPosition().getY(),
                record.getInt("LifeZ"));

        String guard = player.getUUID() + ":" + recordId;
        if (!MATERIALIZING.add(guard)) return findLoadedIdentity(player, recordId, record);
        try {
            // One final identity lookup happens under the materialization guard. This catches a
            // fighter restored by the same server tick before a second IT request can make a copy.
            AmbientFighterEntity restored = findLoadedIdentity(player, recordId, record);
            if (restored != null) return restored;
            AmbientFighterEntity spawned = AmbientFighterSpawner.spawnRememberedSignalAt(player, record.getCompound("Profile"), recordId,
                    Math.max(1, record.getInt("Encounters")), record.getInt("Relationship"),
                    record.getBoolean("Rescued"), life);
            if (spawned == null) return null;

            // Do not refresh the newly materialized UUID before reconciling identities. The
            // remembered LifeEntityUUID still points at the genuine persistent actor and is the
            // strongest signal if its chunk finished loading during materialization. Re-resolving
            // here keeps that actor and discards the temporary copy; if no old actor exists, the
            // spawned entity is rebound and becomes the sole canonical instance.
            AmbientFighterEntity canonical = findLoadedIdentity(player, recordId, record);
            PENDING_RECONCILIATIONS.put(pendingKey(player.getUUID(), recordId),
                    new PendingReconciliation(player.getUUID(), recordId, 40));
            return canonical == null ? spawned : canonical;
        } finally {
            MATERIALIZING.remove(guard);
        }
    }

    private static String pendingKey(UUID playerId, UUID recordId) {
        return playerId + ":" + recordId;
    }

    /**
     * Resolve one remembered person through every stable identity we persist. Old saves may have
     * a stale/missing memory binding even though the original entity is alive; IT must rebind that
     * exact actor instead of spawning a second copy. If an older IT bug already left two loaded
     * instances with the same logical identity, the explicit lock-on repairs that impossible state
     * by retaining the best canonical match and discarding only the duplicate identity instances.
     */
    private static AmbientFighterEntity findLoadedIdentity(ServerPlayer player, UUID recordId, CompoundTag record) {
        if (player == null || player.getServer() == null || recordId == null) return null;
        UUID entityId = record != null && record.hasUUID("LifeEntityUUID") ? record.getUUID("LifeEntityUUID") : null;
        UUID socialId = rememberedSocialIdentity(record);
        String lifeDimension = record == null ? "" : record.getString("LifeDimension");
        double lifeX = record != null && record.contains("LifeX") ? record.getInt("LifeX") + 0.5D : 0.0D;
        double lifeY = record != null && record.contains("LifeY") ? record.getInt("LifeY") : 0.0D;
        double lifeZ = record != null && record.contains("LifeZ") ? record.getInt("LifeZ") + 0.5D : 0.0D;

        List<AmbientFighterEntity> matches = new ArrayList<>();
        AmbientFighterEntity canonical = null;
        int bestRank = Integer.MAX_VALUE;
        double bestDistance = Double.MAX_VALUE;
        for (ServerLevel level : player.getServer().getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (!(entity instanceof AmbientFighterEntity fighter) || !fighter.isAlive()) continue;
                boolean exact = entityId != null && entityId.equals(fighter.getUUID());
                boolean recordMatch = recordId.equals(fighter.getMemoryRecordId());
                CompoundTag legacy = fighter.getLegacyData();
                boolean socialMatch = socialId != null && legacy.hasUUID("NpcSocialIdentity")
                        && socialId.equals(legacy.getUUID("NpcSocialIdentity"));
                if (!exact && !recordMatch && !socialMatch) continue;
                matches.add(fighter);
                int rank = exact ? 0 : recordMatch ? 1 : 2;
                double d = (!lifeDimension.isBlank() && lifeDimension.equals(level.dimension().location().toString()))
                        ? fighter.distanceToSqr(lifeX, lifeY, lifeZ) : Double.MAX_VALUE / 4.0D;
                if (canonical == null || rank < bestRank || (rank == bestRank && d < bestDistance)) {
                    canonical = fighter;
                    bestRank = rank;
                    bestDistance = d;
                }
            }
        }
        if (canonical == null) return null;
        rebindRecoveredIdentity(player, canonical, recordId, record);
        for (AmbientFighterEntity duplicate : matches) {
            if (duplicate != canonical) duplicate.discard();
        }
        return canonical;
    }

    private static UUID rememberedSocialIdentity(CompoundTag record) {
        if (record == null || !record.contains("Profile", Tag.TAG_COMPOUND)) return null;
        CompoundTag profile = record.getCompound("Profile");
        if (!profile.contains("Legacy", Tag.TAG_COMPOUND)) return null;
        CompoundTag legacy = profile.getCompound("Legacy");
        return legacy.hasUUID("NpcSocialIdentity") ? legacy.getUUID("NpcSocialIdentity") : null;
    }

    private static void rebindRecoveredIdentity(ServerPlayer player, AmbientFighterEntity fighter, UUID recordId, CompoundTag record) {
        if (fighter == null || recordId == null || record == null) return;
        fighter.bindMemory(player.getUUID(), recordId, Math.max(1, record.getInt("Encounters")),
                record.getInt("Relationship"), record.getBoolean("Rescued"));
        FighterMemoryManager.refreshLoadedProfile(fighter);
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("dmzlivingworld.message.instant_transmission." + key), false);
    }
}
