package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.entity.FighterAlignment;
import com.dmzlivingworld.entity.LWEntities;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Persistent distinction between dead fighters and people permanently removed by assimilation. */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FighterAfterlifeManager {
    public static final String DEAD_SOUL = "LWDeadSoul";
    private static final long RECOVERY_DELAY_TICKS = 20L * 15L;
    private static final long SOUL_RECOVERY_DELAY_TICKS = 20L * 5L;
    private static final String SOUL_RECOVERY_AT = "LWDeadSoulRecoveryAt";
    /* Build the registry key directly.  This avoids linking against the
       remapped Registries.DIMENSION field, which is not present under the
       production 2.2 runtime names and caused a NoSuchFieldError during
       class initialization. */
    private static final ResourceKey<Level> OTHERWORLD = ResourceKey.create(
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecraft", "dimension")),
            ResourceLocation.fromNamespaceAndPath("dragonminez", "otherworld"));

    private FighterAfterlifeManager() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeadSoulDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof AmbientFighterEntity fighter)
                || !(fighter.level() instanceof ServerLevel level)
                || !fighter.getPersistentData().getBoolean(DEAD_SOUL)) return;
        // An afterlife body is only a visible projection of an already archived person. Killing it
        // must never archive the fighter again, consume lives or remove it from the wish registry.
        event.setCanceled(true);
        fighter.setHealth(Math.max(1.0F, fighter.getMaxHealth()));
        fighter.setTarget(null);
        fighter.getNavigation().stop();
        fighter.setDeltaMovement(0.0D, 0.0D, 0.0D);
        fighter.setInvisible(true);
        fighter.setInvulnerable(true);
        fighter.setNoAi(true);
        fighter.getPersistentData().putLong(SOUL_RECOVERY_AT, level.getGameTime() + SOUL_RECOVERY_DELAY_TICKS);
    }

    public static void markAssimilated(AmbientFighterEntity fighter) {
        if (!(fighter.level() instanceof ServerLevel level)) return;
        if (WorldMenaceManager.isWorldMenace(fighter)) return;
        Data data = Data.get(level);
        UUID id = recordId(fighter);
        data.dead.remove(id);
        data.recovering.remove(id);
        data.assimilated.add(id);
        data.setDirty();
    }

    /** Queues a non-final defeat to restore this exact fighter identity after a short delay. */
    public static void scheduleRecovery(AmbientFighterEntity fighter) {
        if (fighter == null || !(fighter.level() instanceof ServerLevel level)
                || WorldMenaceManager.isWorldMenace(fighter)
                || fighter.getPersistentData().getBoolean(NamekAssimilationCompat.ASSIMILATED)) return;
        Data data = Data.get(level);
        UUID id = recordId(fighter);
        if (data.assimilated.contains(id)) return;
        CompoundTag entry = new CompoundTag();
        entry.putUUID("Id", id);
        entry.put("Profile", fighter.writeMemoryProfile());
        entry.putString("Dimension", level.dimension().location().toString());
        entry.putInt("X", fighter.blockPosition().getX());
        entry.putInt("Y", fighter.blockPosition().getY());
        entry.putInt("Z", fighter.blockPosition().getZ());
        entry.putLong("ReturnAt", level.getGameTime() + RECOVERY_DELAY_TICKS);
        data.recovering.put(id, entry);
        data.setDirty();
    }

    public static boolean isRecoveryQueued(ServerLevel level, UUID recordId) {
        return level != null && recordId != null && Data.get(level).recovering.containsKey(recordId);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof AmbientFighterEntity fighter) || !(fighter.level() instanceof ServerLevel level)) return;
        if (WorldMenaceManager.isWorldMenace(fighter) || fighter.getPersistentData().getBoolean(NamekAssimilationCompat.ASSIMILATED)) return;
        if (fighter.getPersistentData().getBoolean(DEAD_SOUL)) return;
        if (!fighter.getPersistentData().getBoolean("LWDeathArchived")) return;
        Data data = Data.get(level);
        UUID id = recordId(fighter);
        if (data.assimilated.contains(id)) return;
        fighter.getPersistentData().putBoolean("LWHasDied", true);
        CompoundTag profile = fighter.writeMemoryProfile();
        profile.putBoolean("HasDied", true);
        CompoundTag entry = new CompoundTag();
        entry.putUUID("Id", id);
        entry.putInt("Alignment", fighter.getAlignment().id());
        entry.put("Profile", profile);
        data.dead.put(id, entry);
        data.trimDead();
        data.setDirty();
        FighterWishIntegration.refresh(level.getServer());
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        // Every afterlife deadline and natural-spawn cadence is expressed in whole seconds
        // (and the spawn interval is always a multiple of 20). Scanning every loaded entity in
        // every dimension each game tick therefore produced identical decisions 19 extra times.
        if (server.getTickCount() % 20 != 0) return;
        Data data = Data.get(server.overworld());
        restoreRecovering(server, data);
        for (UUID forgotten : data.trimDead()) discardSoul(server, forgotten);
        SoulSnapshot souls = scanSouls(server);
        restoreDefeatedSouls(server);

        if (server.getTickCount() % 200 == 0) {
            for (CompoundTag entry : List.copyOf(data.dead.values())) {
                FighterAlignment alignment = FighterAlignment.byId(entry.getInt("Alignment"));
                if (alignment != FighterAlignment.GOOD) continue;
                if (souls.visibleGood >= 5) continue;
                if (ensureGoodSoul(server, entry, souls)) souls.visibleGood++;
            }
            // Evil/neutral dead fighters no longer use DMZ Plus' Hell module. They are
            // represented in the Otherworld as subterranean souls, always below Y=90.
            for (CompoundTag entry : List.copyOf(data.dead.values())) {
                FighterAlignment alignment = FighterAlignment.byId(entry.getInt("Alignment"));
                if (alignment == FighterAlignment.GOOD || isWorldMenaceRecord(entry)) continue;
                if (souls.visibleOtherworld >= 5) break;
                if (ensureSubterraneanSoul(server, entry, souls)) souls.visibleOtherworld++;
            }
        }
    }

    private static void restoreDefeatedSouls(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            long now = level.getGameTime();
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof AmbientFighterEntity fighter) || !fighter.isDeadSoul()) continue;
                long due = fighter.getPersistentData().getLong(SOUL_RECOVERY_AT);
                if (due <= 0L || now < due) continue;
                fighter.getPersistentData().remove(SOUL_RECOVERY_AT);
                fighter.setHealth(fighter.getMaxHealth());
                fighter.setInvisible(false);
                fighter.setInvulnerable(false);
                fighter.setNoAi(false);
            }
        }
    }

    private static void restoreRecovering(MinecraftServer server, Data data) {
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, CompoundTag>> iterator = data.recovering.entrySet().iterator(); iterator.hasNext();) {
            Map.Entry<UUID, CompoundTag> row = iterator.next();
            CompoundTag entry = row.getValue();
            if (now < entry.getLong("ReturnAt")) continue;
            if (data.assimilated.contains(row.getKey()) || FighterLegacyWorldData.get(server.overworld()).isDeadRecord(row.getKey())) {
                iterator.remove(); data.setDirty(); continue;
            }
            boolean alreadyLive = false;
            for (ServerLevel scan : server.getAllLevels()) {
                for (Entity entity : scan.getAllEntities()) {
                    if (entity instanceof AmbientFighterEntity fighter && !fighter.isDeadSoul()
                            && row.getKey().equals(recordId(fighter))) { alreadyLive = true; break; }
                }
                if (alreadyLive) break;
            }
            if (alreadyLive) { iterator.remove(); data.setDirty(); continue; }
            List<ServerPlayer> possiblePlayers = server.getPlayerList().getPlayers().stream()
                    .filter(p -> LivingWorldDimensions.isSupported(p.serverLevel())).toList();
            if (possiblePlayers.isEmpty()) { entry.putLong("ReturnAt", now + 200L); continue; }
            ServerPlayer near = possiblePlayers.get(Math.floorMod(row.getKey().hashCode(), possiblePlayers.size()));
            ServerLevel level = near.serverLevel();
            AmbientFighterEntity fighter = LWEntities.AMBIENT_FIGHTER.get().create(level);
            if (fighter == null) continue;
            fighter.initializeFromMemory(entry.getCompound("Profile"));
            BlockPos ground = AmbientFighterSpawner.findSafeGroundAroundSeparated(level, near.blockPosition(),
                    near.getRandom(), 32, 80, 28, 12.0D);
            if (ground == null) { entry.putLong("ReturnAt", now + 100L); continue; }
            fighter.moveTo(ground.getX() + .5D, ground.getY(), ground.getZ() + .5D, fighter.getRandom().nextFloat() * 360F, 0F);
            if (level.noCollision(fighter) && level.addFreshEntity(fighter)) { iterator.remove(); data.setDirty(); }
            else entry.putLong("ReturnAt", now + 100L);
        }
    }

    private static boolean ensureGoodSoul(MinecraftServer server, CompoundTag entry, SoulSnapshot souls) {
        if (isWorldMenaceRecord(entry)) return false;
        FighterAlignment alignment = FighterAlignment.byId(entry.getInt("Alignment"));
        if (alignment != FighterAlignment.GOOD) return false;
        ServerLevel destination = server.getLevel(OTHERWORLD);
        if (destination == null) return false;
        BlockPos center = souls.kaiosama;
        if (center == null) return false; // Never violate the requested 20-block Kaiosama boundary.
        UUID id = entry.getUUID("Id");
        if (destination == null || souls.ids(destination).contains(id)) return false;
        AmbientFighterEntity soul = LWEntities.AMBIENT_FIGHTER.get().create(destination);
        if (soul == null) return false;
        soul.initializeFromMemory(entry.getCompound("Profile"));
        soul.setDeadSoul(true);
        soul.getPersistentData().putUUID("LWAfterlifeRecord", entry.getUUID("Id"));
        soul.setPersistenceRequired();
        int dx = soul.getRandom().nextInt(31) - 15;
        int dz = soul.getRandom().nextInt(31) - 15;
        BlockPos at = destination.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                center.offset(dx, 0, dz));
        soul.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, soul.getRandom().nextFloat() * 360F, 0F);
        destination.addFreshEntity(soul);
        souls.ids(destination).add(id);
        return true;
    }

    private static boolean ensureSubterraneanSoul(MinecraftServer server, CompoundTag entry, SoulSnapshot souls) {
        ServerLevel destination = server.getLevel(OTHERWORLD);
        if (destination == null || !entry.hasUUID("Id")) return false;
        UUID id = entry.getUUID("Id");
        if (souls.ids(destination).contains(id)) return false;
        AmbientFighterEntity soul = LWEntities.AMBIENT_FIGHTER.get().create(destination);
        if (soul == null) return false;
        RandomSource random = destination.getRandom();
        BlockPos center = destination.getSharedSpawnPos();
        BlockPos at = AmbientFighterSpawner.findSafeGroundAroundSeparated(destination, center, random,
                20, 89, 96, 16.0D);
        if (at == null || at.getY() >= 90) return false;
        soul.initializeFromMemory(entry.getCompound("Profile"));
        soul.moveTo(at.getX() + .5D, at.getY(), at.getZ() + .5D, random.nextFloat() * 360F, 0F);
        soul.setDeadSoul(true);
        soul.getPersistentData().putUUID("LWAfterlifeRecord", id);
        soul.getPersistentData().putBoolean("LWSubterraneanAfterlife", true);
        soul.setPersistenceRequired();
        if (!destination.noCollision(soul) || !destination.addFreshEntity(soul)) return false;
        souls.ids(destination).add(id);
        return true;
    }

    private static SoulSnapshot scanSouls(MinecraftServer server) {
        SoulSnapshot snapshot = new SoulSnapshot();
        for (ServerLevel level : server.getAllLevels()) {
            Set<UUID> ids = snapshot.ids(level);
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof AmbientFighterEntity fighter && fighter.isDeadSoul()) {
                    if (WorldMenaceManager.isWorldMenace(fighter)) {
                        fighter.discard();
                        continue;
                    }
                    if (level.dimension().equals(OTHERWORLD)) {
                        if (fighter.getAlignment() == FighterAlignment.GOOD) snapshot.visibleGood++;
                        else snapshot.visibleOtherworld++;
                    }
                    if (fighter.getPersistentData().hasUUID("LWAfterlifeRecord"))
                        ids.add(fighter.getPersistentData().getUUID("LWAfterlifeRecord"));
                }
                if (snapshot.kaiosama == null && level.dimension().equals(OTHERWORLD)) {
                    ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
                    if (key != null && (key.getPath().contains("kaiosama") || key.getPath().contains("king_kai")))
                        snapshot.kaiosama = entity.blockPosition();
                }
            }
        }
        return snapshot;
    }

    public static boolean canUseNetherHell(AmbientFighterEntity fighter, ResourceKey<Level> dimension) {
        // Kept as a compatibility API for callers from older builds; Hell is no longer used.
        return false;
    }

    /** True when a dead-soul projection is standing in the afterlife assigned to it. */
    public static boolean isProperAfterlifeDimension(AmbientFighterEntity fighter) {
        if (fighter == null || !fighter.isDeadSoul()) return false;
        ResourceKey<Level> dimension = fighter.level().dimension();
        return dimension.equals(OTHERWORLD);
    }

    private static UUID recordId(AmbientFighterEntity fighter) {
        return fighter.getMemoryRecordId() == null ? fighter.getUUID() : fighter.getMemoryRecordId();
    }

    public static List<DeadFighter> deadFighters(ServerLevel level) {
        Data data = Data.get(level);
        List<DeadFighter> result = new ArrayList<>();
        for (CompoundTag entry : data.dead.values()) {
            if (isWorldMenaceRecord(entry)) continue;
            CompoundTag profile = entry.getCompound("Profile");
            String name = profile.getString("Name");
            if (name.isBlank()) name = "Unknown Fighter";
            result.add(new DeadFighter(entry.getUUID("Id"), name, FighterAlignment.byId(entry.getInt("Alignment")), isWantedRecord(entry)));
        }
        result.sort(Comparator.comparing(DeadFighter::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(result);
    }

    public static void revive(ServerPlayer player, UUID wanted, String mode) {
        if (player == null) return;
        Data data = Data.get(player.serverLevel());
        List<UUID> selected = new ArrayList<>();
        for (Map.Entry<UUID, CompoundTag> entry : data.dead.entrySet()) {
            if (isWorldMenaceRecord(entry.getValue())) continue;
            FighterAlignment alignment = FighterAlignment.byId(entry.getValue().getInt("Alignment"));
            boolean wantedRecord = isWantedRecord(entry.getValue());
            boolean matches = "ALL".equals(mode)
                    || "ALL_GOOD".equals(mode) && alignment == FighterAlignment.GOOD
                    || "ALL_WANTED".equals(mode) && wantedRecord
                    || "ALL_NEUTRAL".equals(mode) && alignment != FighterAlignment.GOOD && !wantedRecord
                    || "ONE".equals(mode) && wanted != null && wanted.equals(entry.getKey());
            if (matches) selected.add(entry.getKey());
        }
        if (selected.isEmpty()) return;
        for (UUID id : selected) {
            CompoundTag record = data.dead.remove(id);
            FighterLegacyWorldData.get(player.serverLevel()).reviveRecord(id);
            discardSoul(player.getServer(), id);
            if (record != null) spawnRevived(player, record);
        }
        data.setDirty();
        FighterWishIntegration.refresh(player.getServer());
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                selected.size() == 1 ? "dmzlivingworld.message.afterlife.revived.one"
                        : "dmzlivingworld.message.afterlife.revived.many", selected.size()), false);
    }

    private static void spawnRevived(ServerPlayer player, CompoundTag record) {
        ServerLevel level = LivingWorldDimensions.isSupported(player.serverLevel())
                ? player.serverLevel() : player.getServer().overworld();
        AmbientFighterEntity fighter = LWEntities.AMBIENT_FIGHTER.get().create(level);
        if (fighter == null) return;
        CompoundTag profile = record.getCompound("Profile").copy();
        CompoundTag legacy = profile.getCompound("Legacy").copy();
        legacy.putInt("Deaths", 0);
        legacy.putInt("LWCombatLivesUsed", 0);
        profile.put("Legacy", legacy);
        fighter.initializeFromMemory(profile);
        fighter.setDeadSoul(false);
        fighter.getPersistentData().remove("LWAfterlifeRecord");
        fighter.setPersistenceRequired();
        BlockPos center = level == player.serverLevel() ? player.blockPosition() : level.getSharedSpawnPos();
        int radius = 4 + Math.floorMod(record.getUUID("Id").hashCode(), 7);
        double angle = Math.floorMod(record.getUUID("Id").hashCode() * 31, 360) * Math.PI / 180D;
        BlockPos horizontal = center.offset((int)Math.round(Math.cos(angle) * radius), 0,
                (int)Math.round(Math.sin(angle) * radius));
        BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, horizontal);
        fighter.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, fighter.getRandom().nextFloat() * 360F, 0F);
        if (level.addFreshEntity(fighter)) FighterMemoryManager.restoreRevivedBond(fighter);
    }

    private static void discardSoul(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof AmbientFighterEntity fighter
                        && fighter.getPersistentData().hasUUID("LWAfterlifeRecord")
                        && id.equals(fighter.getPersistentData().getUUID("LWAfterlifeRecord"))) fighter.discard();
            }
        }
    }

    /** Administrative world reset hook: no dead/assimilated identity may survive a fresh start. */
    public static void resetData(MinecraftServer server) {
        if (server == null) return;
        Data data = Data.get(server.overworld());
        data.dead.clear();
        data.assimilated.clear();
        data.recovering.clear();
        data.setDirty();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof AmbientFighterEntity fighter && fighter.isDeadSoul()) fighter.discard();
            }
        }
    }

    private static boolean isWorldMenaceRecord(CompoundTag entry) {
        return entry != null && WorldMenaceManager.isWorldMenaceProfile(entry.getCompound("Profile"));
    }

    private static boolean isWantedRecord(CompoundTag entry) {
        return entry != null && entry.getCompound("Profile").getInt("WantedLevel") > 0;
    }

    private static final class SoulSnapshot {
        private final Map<ResourceKey<Level>, Set<UUID>> idsByDimension = new HashMap<>();
        private int visibleGood;
        private int visibleOtherworld;
        private BlockPos kaiosama;

        private Set<UUID> ids(ServerLevel level) {
            return idsByDimension.computeIfAbsent(level.dimension(), ignored -> new HashSet<>());
        }
    }

    public record DeadFighter(UUID id, String name, FighterAlignment alignment, boolean wanted) {}

        public static final class Data extends SavedData {
        private static final String NAME = "dmzlivingworld_afterlife_v1";
        private final Map<UUID, CompoundTag> dead = new LinkedHashMap<>();
        private final Map<UUID, CompoundTag> recovering = new LinkedHashMap<>();
        private final Set<UUID> assimilated = new HashSet<>();

        static Data get(ServerLevel level) {
            Data data = level.getServer().overworld().getDataStorage().computeIfAbsent(Data::load, Data::new, NAME);
            if (data.dead.entrySet().removeIf(entry -> isWorldMenaceRecord(entry.getValue()))) data.setDirty();
            return data;
        }
        static Data load(CompoundTag root) {
            Data data = new Data();
            for (Tag raw : root.getList("Dead", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag)raw;
                if (entry.hasUUID("Id") && !isWorldMenaceRecord(entry)) data.dead.put(entry.getUUID("Id"), entry.copy());
            }
            for (Tag raw : root.getList("Assimilated", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag)raw;
                if (entry.hasUUID("Id")) data.assimilated.add(entry.getUUID("Id"));
            }
            for (Tag raw : root.getList("Recovering", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag)raw;
                if (entry.hasUUID("Id")) data.recovering.put(entry.getUUID("Id"), entry.copy());
            }
            data.trimDead();
            return data;
        }
        private List<UUID> trimDead() {
            List<UUID> removed = new ArrayList<>();
            int cap = LivingWorldConfig.maxRememberedDeadFighters();
            while (dead.size() > cap) {
                Iterator<UUID> iterator = dead.keySet().iterator();
                if (!iterator.hasNext()) break;
                UUID id = iterator.next();
                iterator.remove();
                removed.add(id);
            }
            if (!removed.isEmpty()) setDirty();
            return removed;
        }
        @Override public CompoundTag save(CompoundTag root) {
            ListTag deadList = new ListTag(); this.dead.values().forEach(e -> deadList.add(e.copy())); root.put("Dead", deadList);
            ListTag assimilatedList = new ListTag();
            for (UUID id : assimilated) { CompoundTag e = new CompoundTag(); e.putUUID("Id", id); assimilatedList.add(e); }
            root.put("Assimilated", assimilatedList);
            ListTag recoveringList = new ListTag(); this.recovering.values().forEach(e -> recoveringList.add(e.copy())); root.put("Recovering", recoveringList);
            return root;
        }
    }
}
