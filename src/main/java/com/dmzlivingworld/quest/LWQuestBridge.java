package com.dmzlivingworld.quest;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dragonminez.common.quest.Difficulty;
import com.dragonminez.common.quest.PlayerQuestData;
import com.dragonminez.common.quest.Quest;
import com.dragonminez.common.quest.QuestObjectiveRegistry;
import com.dragonminez.common.quest.QuestRegistry;
import com.dragonminez.common.quest.QuestService;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.stats.StatsProvider;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Issue #15 Q2 - Living World faction requests become first-class quest records
 * in DragonMineZ's shared quest engine, the store the Now menu reads. This is
 * the integration the owner ruled for: Sparking's content and machinery stay
 * live and LW's requests join them instead of growing a parallel tracker.
 *
 * <p>The bridge has two halves. At {@code ServerAboutToStartEvent} the
 * installer writes five archetype quest JSONs into the world's
 * {@code dragonminez/sidequests/livingworld/} folder - before DragonMineZ's
 * single {@code QuestRegistry.loadAll} at server starting, so the engine picks
 * them up in its normal load. At runtime three hooks in
 * {@code FactionRequestManager} mirror the request lifecycle: accept funnels
 * through {@code setRequest}, success through {@code finishSuccess} (which
 * clears the request last), and every other end (abandon, expiry,
 * invalidation) through {@code clearRequest} - which only fails a record that
 * is not already complete, so success can never degrade into failure.</p>
 *
 * <p>The archetype quests are SIDEQUESTs behind a never-met {@code QUEST}
 * prerequisite: the tree can render them (the registry syncs unfiltered) but
 * cannot start them manually - only an accepted faction request opens one.
 * Engine objective progress mirroring (live percent in the tree) and reward
 * content are follow-up work recorded on #15.</p>
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LWQuestBridge {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Key the quest record is stored under in the request tag. */
    static final String QUEST_KEY_TAG = "LWQuestKey";
    /** Tracked-quest id to restore when the record closes, stored in the request tag. */
    static final String PREV_TRACKED_TAG = "LWPrevTracked";
    private static final String RESOURCE_DIR = "/dmzlivingworld/quests/";

    /**
     * One archetype per request type the Active Quest surface supports
     * ({@code isSupportedRequestType}: four supply types plus patrol).
     */
    private static final String[] BUCKET_KEYS = {
        "lw_provisions", "lw_materials", "lw_war_stockpile", "lw_reparations", "lw_patrol" };

    private LWQuestBridge() {}

    /**
     * Registers {@link LWProgressObjective} with DragonMineZ's objective
     * registry - the engine's official extension point for third-party
     * objective types. Runs from common setup on both dists, before any quest
     * load or client sync, so the type validates, parses and renders as a
     * first-class objective instead of a placeholder. Idempotent.
     */
    public static void registerObjective() {
        if (QuestObjectiveRegistry.isRegistered(LWProgressObjective.TYPE_KEY)) return;
        QuestObjectiveRegistry.register(LWProgressObjective.TYPE_KEY,
                json -> new LWProgressObjective(
                        Math.max(1, json.has("count") ? json.get("count").getAsInt() : 1)),
                (objective, out) -> out.addProperty("count", objective.getRequired()),
                objective -> Component.translatable("quest.dmzlivingworld.objective.progress"));
    }

    @SubscribeEvent
    public static void onAboutToStart(ServerAboutToStartEvent event) {
        if (!LivingWorldConfig.lwQuestTrackerEnabled()) return;
        install(event.getServer());
    }

    /**
     * Writes the archetype quest files into the world's sidequest folder.
     * Idempotent - the files are ours and always overwritten with this build's
     * content. Public so the gametest can prove the install -> engine-load chain.
     */
    public static void install(MinecraftServer server) {
        Path dir = server.getWorldPath(LevelResource.ROOT)
                .resolve("dragonminez").resolve("sidequests").resolve("livingworld");
        int written = 0;
        try {
            Files.createDirectories(dir);
            for (String key : BUCKET_KEYS) {
                try (InputStream in = LWQuestBridge.class.getResourceAsStream(RESOURCE_DIR + key + ".json")) {
                    if (in == null) {
                        LOGGER.error("[Quest] Missing bundled quest resource {}{}.json", RESOURCE_DIR, key);
                        continue;
                    }
                    Files.copy(in, dir.resolve(key + ".json"), StandardCopyOption.REPLACE_EXISTING);
                    written++;
                }
            }
        } catch (IOException e) {
            LOGGER.error("[Quest] Could not install faction-request quest records into {}", dir, e);
            return;
        }
        LOGGER.info("[Quest] Installed {}/{} faction-request quest records into {}", written, BUCKET_KEYS.length, dir);
    }

    /**
     * The accept funnel: called from {@code setRequest} once the request tag is
     * stored. Records the quest in {@code PlayerQuestData}, remembers the
     * previously tracked quest in the request tag for later restoration, and
     * syncs so the Now menu shows the request immediately.
     */
    public static void onRequestAccepted(ServerPlayer player, String type, CompoundTag req) {
        if (player == null || req == null || !LivingWorldConfig.lwQuestTrackerEnabled()) return;
        String key = questKey(type);
        if (key == null) return;
        PlayerQuestData pqd = questData(player);
        if (pqd == null) return;
        Quest quest = QuestRegistry.getQuest(key);
        if (quest == null) {
            // Installer disabled or failed: the LW flow must stay unaffected.
            LOGGER.warn("[Quest] Request record {} missing from the registry; request stays untracked.", key);
            return;
        }
        // A new request replaces any other open LW record (mutual exclusion
        // mirrors LW's single active request).
        for (String other : BUCKET_KEYS) {
            if (!other.equals(key) && pqd.isQuestAccepted(other) && !pqd.isQuestCompleted(other)) {
                pqd.failQuest(other);
            }
        }
        PlayerQuestData.QuestStatus status = pqd.getQuestStatus(key);
        if (status == PlayerQuestData.QuestStatus.SUCCESS) {
            pqd.restartCompletedQuest(key);
        } else if (status == PlayerQuestData.QuestStatus.FAILED) {
            pqd.restartFailedQuest(key);
        }
        String prev = pqd.getTrackedQuestId();
        req.putString(QUEST_KEY_TAG, key);
        if (prev != null && !prev.isBlank() && !prev.equals(key)) {
            req.putString(PREV_TRACKED_TAG, prev);
        }
        pqd.acceptQuest(key);
        pqd.setObjectiveProgress(key, 0, 0);
        pqd.setQuestAcceptedGameTime(key, player.serverLevel().getGameTime());
        pqd.setAcceptedDimension(key, player.level().dimension().location().toString());
        pqd.setObjectiveSignature(key, QuestService.objectiveSignature(quest));
        Difficulty difficulty = pqd.getDifficulty();
        pqd.setQuestDifficulty(key, difficulty != null ? difficulty : Difficulty.NORMAL);
        pqd.setTrackedQuestId(key);
        QuestService.syncQuestState(player);
    }

    /**
     * The success funnel: called from {@code finishSuccess} before it clears the
     * request. Completes the record, restores the previously tracked quest, and
     * claims through the engine's reward path (empty reward arrays claim
     * nothing - reward content is an owner tuning call on #15).
     */
    public static void onRequestCompleted(ServerPlayer player, CompoundTag req) {
        if (player == null || req == null || !LivingWorldConfig.lwQuestTrackerEnabled()) return;
        String key = recordKey(req);
        if (key == null) return;
        PlayerQuestData pqd = questData(player);
        if (pqd == null || !pqd.isQuestAccepted(key) || pqd.isQuestCompleted(key)) return;
        pqd.setObjectiveProgress(key, 0, 100);
        pqd.completeQuest(key);
        restoreTracked(pqd, req, key);
        QuestService.claimRewards(player, key);
        QuestService.syncQuestState(player);
    }

    /**
     * Live progress mirror (Q2b): called from LW's per-request tracker tick
     * while a supported request is open. Writes the request's percent into the
     * engine record's objective progress - the store the Now menu and quest
     * tree read - and syncs only when the value actually moved.
     */
    public static void onRequestProgress(ServerPlayer player, CompoundTag req) {
        if (player == null || req == null || !LivingWorldConfig.lwQuestTrackerEnabled()) return;
        String key = recordKey(req);
        if (key == null) return;
        int percent = requestPercent(req);
        if (percent < 0) return;
        PlayerQuestData pqd = questData(player);
        if (pqd == null || !pqd.isQuestAccepted(key) || pqd.isQuestCompleted(key)) return;
        if (pqd.getObjectiveProgress(key, 0) == percent) return;
        pqd.setObjectiveProgress(key, 0, percent);
        QuestService.syncQuestState(player);
    }

    /**
     * The engine-record percent for a live request tag, 0-100, or -1 when the
     * type has no record. Supply requests measure gathered against needed
     * across the exact basket; patrol measures route legs against route
     * length - the same numbers the Active Quest HUD renders, so both views
     * agree on one source.
     */
    public static int requestPercent(CompoundTag req) {
        if (req == null) return -1;
        String type = req.getString("Type");
        if (questKey(type) == null) return -1;
        if ("PATROL".equals(type)) {
            if (!req.getBoolean("Started")) return 0;
            int total = req.contains("PatrolRoute", Tag.TAG_LIST)
                    ? Math.max(1, req.getList("PatrolRoute", Tag.TAG_COMPOUND).size()) : 5;
            int leg = Math.min(total, Math.max(1, req.getInt("PatrolLeg") + 1));
            return Math.min(100, leg * 100 / total);
        }
        ListTag items = req.getList("SupplyItems", Tag.TAG_COMPOUND);
        int need = 0;
        int have = 0;
        for (int i = 0; i < items.size(); i++) {
            CompoundTag line = items.getCompound(i);
            int lineNeed = Math.max(0, line.getInt("Need"));
            need += lineNeed;
            have += Math.min(lineNeed, Math.max(0, line.getInt("Progress")));
        }
        return need <= 0 ? 0 : Math.min(100, have * 100 / need);
    }

    /**
     * The abandon/expiry/invalidation funnel: called from {@code clearRequest}
     * while the request tag is still readable. Fails the record only when it is
     * open - {@code finishSuccess} completes it first, so successful requests
     * never degrade into failures.
     */
    public static void onRequestRemoved(ServerPlayer player, CompoundTag active) {
        if (player == null || active == null || !LivingWorldConfig.lwQuestTrackerEnabled()) return;
        String key = recordKey(active);
        if (key == null) return;
        PlayerQuestData pqd = questData(player);
        if (pqd == null || !pqd.isQuestAccepted(key) || pqd.isQuestCompleted(key)) return;
        pqd.failQuest(key);
        restoreTracked(pqd, active, key);
        QuestService.syncQuestState(player);
    }

    /** The archetype quest id for a supported request type, or null for transient types. */
    static String questKey(String type) {
        if (type == null || type.isBlank()) return null;
        return switch (type) {
            case "PROVISIONS" -> "lw_provisions";
            case "MATERIALS" -> "lw_materials";
            case "WAR_STOCKPILE" -> "lw_war_stockpile";
            case "REPARATIONS" -> "lw_reparations";
            case "PATROL" -> "lw_patrol";
            default -> null;
        };
    }

    /** The record key stored in the tag, falling back to the live request type. */
    public static String recordKey(CompoundTag tag) {
        String key = tag.getString(QUEST_KEY_TAG);
        if (key.isBlank()) {
            String mapped = questKey(tag.getString("Type"));
            return mapped == null ? null : mapped;
        }
        return key;
    }

    /** Puts the player's previous tracked quest back when it is still open. */
    private static void restoreTracked(PlayerQuestData pqd, CompoundTag tag, String key) {
        String prev = tag.getString(PREV_TRACKED_TAG);
        if (prev.isBlank() || prev.equals(key)) return;
        if (pqd.isQuestAccepted(prev) && !pqd.isQuestCompleted(prev)) {
            pqd.setTrackedQuestId(prev);
        }
    }

    private static PlayerQuestData questData(ServerPlayer player) {
        StatsData data = StatsProvider.get(StatsCapability.INSTANCE, player).resolve().orElse(null);
        return data == null ? null : data.getPlayerQuestData();
    }
}
