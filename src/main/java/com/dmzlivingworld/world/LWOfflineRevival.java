package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.client.LWLang;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.server.storage.StorageManager;
import com.dragonminez.server.util.BabaReviveService;
import com.dragonminez.server.world.dimension.OtherworldDimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Living World's own offline revival store (issue #17 W4, the owner's
 * LW-absorbs decision): dead offline players are recorded at logout, a spent
 * wish marks one for their next login, and the login revives them near where
 * they fell - never on a guess ({@link LWOfflineRules} decides). The store is
 * the durable replacement for Sparking's {@code dmzsparking_offline_revival};
 * until stand-down the shared offer list dedupes against Sparking's marks so
 * nobody is marked twice. The waiting tick folds into
 * {@link com.dmzlivingworld.world.SparManager#onServerTick} (no new handler).
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID)
public final class LWOfflineRevival extends SavedData {
    private static final String NAME = "livingworld_offline_revival";
    /** Ticks between revive attempts per waiting player (the 5-t drill cadence). */
    private static final int TICK_STEP = 5;

    private final Map<UUID, LWOfflineRules.Dead> dead = new LinkedHashMap<>();
    private final Map<UUID, LWOfflineRules.Mark> marks = new LinkedHashMap<>();
    private static final Map<UUID, Integer> WAITING = new ConcurrentHashMap<>();

    private LWOfflineRevival() {}

    public static LWOfflineRevival of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                LWOfflineRevival::load, LWOfflineRevival::new, NAME);
    }

    // ------------------------------------------------------------- marking

    /**
     * Marks the requested players for their next login. Returns the marked
     * ids plus the refusals; online players and already-marked players are
     * refused by the pure rule through this store's atomic put.
     */
    public static LWOfflineRules.Marked mark(ServerPlayer wisher, List<UUID> requested,
            int room) {
        LWOfflineRevival store = of(wisher.server);
        return LWOfflineRules.mark(requested,
                id -> wisher.server.getPlayerList().getPlayer(id) != null,
                store::deadOf, room,
                (id, mark) -> store.putMark(id, mark),
                id -> {
                    LWOfflineRules.Dead dead = store.deadOf(id);
                    return new LWOfflineRules.Mark(
                            dead == null ? String.valueOf(id) : dead.name(),
                            wisher.getGameProfile().getName(), wisher.getUUID(),
                            "", dead == null ? -1 : dead.deaths());
                });
    }

    /** The atomic put (the pure rule's {@code Marker}). */
    private boolean putMark(UUID id, LWOfflineRules.Mark mark) {
        if (marks.containsKey(id)) return false;
        marks.put(id, mark);
        setDirty();
        return true;
    }

    /** The offline dead without pending marks - the shared offer list's rows. */
    public static List<Map.Entry<UUID, String>> listed(MinecraftServer server, int most) {
        LWOfflineRevival store = of(server);
        List<Map.Entry<UUID, String>> out = new ArrayList<>();
        store.dead.forEach((id, dead) -> {
            if (server.getPlayerList().getPlayer(id) == null
                    && !store.marks.containsKey(id)
                    && !SparkingMarkDedupe.marked(server, id)) {
                out.add(Map.entry(id, LWOfflineRules.rowLabel(dead.name())));
            }
        });
        out.sort(Comparator.comparing(Map.Entry::getValue, String.CASE_INSENSITIVE_ORDER));
        return out.size() > most ? List.copyOf(out.subList(0, most)) : List.copyOf(out);
    }

    // ------------------------------------------------------- death tracking

    /** Records the player's dead/alive fact at logout and server stop. */
    public static void note(ServerPlayer player) {
        if (StorageManager.isLoadPending(player)) return;
        StatsData stats = data(player);
        if (stats == null) return;
        LWOfflineRevival store = of(player.server);
        UUID id = player.getUUID();
        boolean deadPerson = stats.getStatus() != null
                && stats.getStatus().isHasCreatedCharacter()
                && !stats.getStatus().isAlive();
        LWOfflineRules.Dead now = deadPerson
                ? new LWOfflineRules.Dead(player.getGameProfile().getName(),
                        stats.getStatus().getDeathCount())
                : null;
        if (now == null) {
            if (store.dead.remove(id) != null) store.setDirty();
            return;
        }
        if (!now.equals(store.dead.get(id))) {
            store.dead.put(id, now);
            store.setDirty();
        }
    }

    // -------------------------------------------------------- login revival

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (of(player.server).marks.containsKey(player.getUUID())) {
            WAITING.put(player.getUUID(), 0);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        WAITING.remove(player.getUUID());
        note(player);
    }

    @SubscribeEvent
    public static void onStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            note(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        WAITING.clear();
    }

    /** The waiting-login revival, folded from SparManager's server tick. */
    public static void tick(MinecraftServer server) {
        if (WAITING.isEmpty()) return;
        for (UUID id : new ArrayList<>(WAITING.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || player.isRemoved()) {
                WAITING.remove(id);
                continue;
            }
            if (StorageManager.isLoadPending(player)) {
                int waited = WAITING.merge(id, TICK_STEP, Integer::sum);
                if (waited < LWOfflineRules.LOAD_PATIENCE_TICKS) continue;
                WAITING.remove(id);
                player.displayClientMessage(LWLang.text("offline.not_loaded")
                        .copy().withStyle(ChatFormatting.RED), false);
                continue;
            }
            WAITING.remove(id);
            arrive(server, player);
        }
    }

    private static void arrive(MinecraftServer server, ServerPlayer player) {
        LWOfflineRevival store = of(server);
        LWOfflineRules.Mark mark = store.marks.get(player.getUUID());
        StatsData stats = data(player);
        if (mark == null || stats == null) return;
        boolean alive = stats.getStatus() != null && (stats.getStatus().isAlive()
                || !stats.getStatus().isHasCreatedCharacter());
        int deaths = stats.getStatus() == null ? -1 : stats.getStatus().getDeathCount();
        Place place = alive || deaths != mark.deaths()
                ? null : place(server, player);
        LWOfflineRules.Outcome outcome = LWOfflineRules.decide(alive, deaths,
                mark.deaths(), place != null && place.spot() != null);
        switch (outcome) {
            case LAPSED_ALIVE -> {
                store.drop(player.getUUID());
                player.displayClientMessage(LWLang.text("offline.lapsed_alive")
                        .copy().withStyle(ChatFormatting.GRAY), false);
            }
            case LAPSED_DIED -> {
                store.drop(player.getUUID());
                player.displayClientMessage(LWLang.text("offline.lapsed_died")
                        .copy().withStyle(ChatFormatting.GRAY), false);
            }
            case NO_PLACE -> player.displayClientMessage(LWLang.text("offline.no_place")
                    .copy().withStyle(ChatFormatting.RED), false);
            default -> {
            }
        }
        if (outcome != LWOfflineRules.Outcome.REVIVE || place == null
                || place.spot() == null) return;
        player.teleportTo(place.level(), place.spot().x, place.spot().y,
                place.spot().z, player.getYRot(), 0.0F);
        player.fallDistance = 0.0F;
        if (!store.take(player.getUUID(), mark)) return;
        store.dead.remove(player.getUUID());
        BabaReviveService.reviveFully(player, stats);
        player.displayClientMessage(LWLang.text("offline.back",
                mark.by()).copy().withStyle(ChatFormatting.GOLD), false);
        ServerPlayer wisher = mark.byId() == null ? null
                : server.getPlayerList().getPlayer(mark.byId());
        if (wisher != null) {
            wisher.displayClientMessage(LWLang.text("offline.back_wisher",
                    player.getGameProfile().getName()).copy()
                    .withStyle(ChatFormatting.GOLD), false);
        }
    }

    /** A standing spot near where the player fell, or the world spawn. */
    private record Place(ServerLevel level, Vec3 spot) {}

    private static Place place(MinecraftServer server, ServerPlayer player) {
        GlobalPos death = player.getLastDeathLocation().orElse(null);
        ServerLevel level = death == null ? null
                : server.getLevel(death.dimension());
        if (level != null && level.dimension() != Level.OVERWORLD
                && !isOtherworld(level)) {
            Vec3 found = safeSpot(level, death.pos());
            if (found != null) return new Place(level, found);
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        Vec3 found = safeSpot(overworld, spawn);
        return found != null ? new Place(overworld, found)
                : new Place(overworld, Vec3.atBottomCenterOf(spawn.above()));
    }

    private static boolean isOtherworld(ServerLevel level) {
        try {
            return level.dimension() == OtherworldDimension.OTHERWORLD_KEY;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** The first standing spot (solid below, two air) within the reach. */
    private static Vec3 safeSpot(ServerLevel level, BlockPos around) {
        for (int radius = 0; radius <= LWOfflineRules.REACH; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    for (int dy = -2; dy <= 2; dy++) {
                        BlockPos at = around.offset(dx, dy, dz);
                        if (standing(level, at)) {
                            return Vec3.atBottomCenterOf(at.above());
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean standing(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).isAir()
                && level.getBlockState(at.above()).isAir()
                && !level.getBlockState(at.below()).isAir()
                && level.getBlockState(at.below()).getBlock() != Blocks.LAVA
                && level.getFluidState(at).isEmpty()
                && level.getFluidState(at.above()).isEmpty();
    }

    /** The marked person's display name, for the wisher's confirmation line. */
    public static String markName(MinecraftServer server, UUID id) {
        LWOfflineRules.Mark mark = of(server).marks.get(id);
        return mark == null ? String.valueOf(id) : mark.name();
    }

    // ------------------------------------------------------------- plumbing

    private boolean take(UUID target, LWOfflineRules.Mark mark) {
        boolean removed = marks.remove(target, mark);
        if (removed) setDirty();
        return removed;
    }

    private void drop(UUID target) {
        if (marks.remove(target) != null) setDirty();
    }

    private LWOfflineRules.Dead deadOf(UUID id) {
        return dead.get(id);
    }

    private static LWOfflineRevival load(CompoundTag tag) {
        LWOfflineRevival store = new LWOfflineRevival();
        CompoundTag dead = tag.getCompound("Dead");
        for (String key : dead.getAllKeys()) {
            UUID id = uuid(key);
            CompoundTag entry = dead.getCompound(key);
            if (id == null || !entry.contains("Deaths")) continue;
            store.dead.put(id, new LWOfflineRules.Dead(entry.getString("Name"),
                    entry.getInt("Deaths")));
        }
        CompoundTag marks = tag.getCompound("Marks");
        for (String key : marks.getAllKeys()) {
            UUID id = uuid(key);
            CompoundTag entry = marks.getCompound(key);
            if (id == null) continue;
            if (!entry.contains("Deaths")) continue;
            store.marks.put(id, new LWOfflineRules.Mark(entry.getString("Name"),
                    entry.getString("By"), entry.hasUUID("ById")
                            ? entry.getUUID("ById") : null,
                    entry.getString("Dragon"), entry.getInt("Deaths")));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag deadTag = new CompoundTag();
        dead.forEach((id, dead) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Name", dead.name());
            entry.putInt("Deaths", dead.deaths());
            deadTag.put(id.toString(), entry);
        });
        tag.put("Dead", deadTag);
        CompoundTag marksTag = new CompoundTag();
        marks.forEach((id, mark) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Name", mark.name());
            entry.putString("By", mark.by());
            if (mark.byId() != null) entry.putUUID("ById", mark.byId());
            entry.putString("Dragon", mark.dragon());
            if (mark.deaths() >= 0) entry.putInt("Deaths", mark.deaths());
            marksTag.put(id.toString(), entry);
        });
        tag.put("Marks", marksTag);
        return tag;
    }

    private static UUID uuid(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }

    /**
     * Until stand-down the shared offer list dedupes against Sparking's marks
     * through this fail-safe probe: unreadable reads as unmarked (the worst
     * case is one duplicated row, never a lost mark).
     */
    private static final class SparkingMarkDedupe {
        private static volatile boolean resolved;
        private static java.lang.reflect.Method of;
        private static java.lang.reflect.Field marks;

        private static boolean marked(MinecraftServer server, UUID id) {
            try {
                resolve();
                if (of == null || marks == null) return false;
                Object store = of.invoke(null, server);
                if (store == null) return false;
                Map<?, ?> map = (Map<?, ?>) marks.get(store);
                return map != null && map.containsKey(id);
            } catch (RuntimeException | ReflectiveOperationException e) {
                return false;
            }
        }

        private static void resolve() throws ReflectiveOperationException {
            if (resolved) return;
            resolved = true;
            Class<?> type = Class.forName("com.yami.dmzsparking.living.OfflineRevival");
            of = type.getDeclaredMethod("of", MinecraftServer.class);
            of.setAccessible(true);
            marks = type.getDeclaredField("marks");
            marks.setAccessible(true);
        }
    }
}
