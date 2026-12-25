package com.dmzlivingworld.training;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.compat.CharacterSlotsCompat;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.network.LWTrialActionPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket.Req;
import com.dmzlivingworld.network.LWTrialMenuPacket.Row;
import com.dmzlivingworld.network.LWNetwork;
import com.dragonminez.common.alignment.NpcDispositionService;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ProgressionSyncS2C;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The master trials' server side (issue #16 T7b): resolves the teacher, builds
 * the offered-kind rows with their earned/ready state and requirement lines,
 * and routes start requests. Panel state follows the god ki menu (token,
 * expiry, rate limit). Run state stays memory-only once the bodies land in
 * T7c+; this slice wires the full menu and the KIBITO instant grant, whose
 * Sparking body skips the bout entirely.
 */
@Mod.EventBusSubscriber(modid = com.dmzlivingworld.LivingWorldMod.MOD_ID)
public final class LWTrialManager {
    /** Panel lifetime and the action rate limit - the god ki menu's pacing. */
    private static final long PANEL_TICKS = 1200L;
    private static final long ACTION_INTERVAL_TICKS = 4L;

    private static final Map<UUID, Panel> PANELS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();

    private record Panel(UUID token, long expires) {}

    /** The teacher keys the offer table knows, lower-case. */
    private static final List<String> TEACHERS = List.of("gohan", "frieza", "goku",
            "oldkai", "cell", "broly", "zamasu", "gero");

    private LWTrialManager() {}

    /** Opens the trial menu on the nearest resolvable master (the command path). */
    public static void openMenu(ServerPlayer player) {
        if (player == null) return;
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        if (!LivingWorldConfig.lwTrainingEnabled()
                || !LivingWorldConfig.lwTrainingTrialsEnabled()) {
            send(player, false, 0, "", LWLang.text("trial.disabled"));
            return;
        }
        Entity teacher = nearestTeacher(player);
        if (teacher == null) {
            player.displayClientMessage(LWLang.text("trial.no_teacher")
                    .copy().withStyle(ChatFormatting.RED), false);
            return;
        }
        PANELS.put(player.getUUID(), new Panel(UUID.randomUUID(), now + PANEL_TICKS));
        send(player, true, teacher.getId(),
                teacherKey(teacher), Component.empty());
    }

    /** Menu action: refresh the rows or ask to start a kind at a stage. */
    public static void action(ServerPlayer player, UUID token, int entityId, int kind,
            int stage) {
        if (player == null) return;
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Panel panel = PANELS.get(player.getUUID());
        if (panel == null || token == null || !panel.token().equals(token)
                || now > panel.expires()) return;
        if (kind < LWTrialActionPacket.REFRESH || kind >= LWTrialRules.Kind.values().length) {
            return;
        }
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        PANELS.put(player.getUUID(), new Panel(panel.token(), now + PANEL_TICKS));
        if (kind == LWTrialActionPacket.REFRESH) {
            Entity teacher = player.serverLevel().getEntity(entityId);
            if (teacher == null) {
                send(player, false, 0, "", Component.empty());
                return;
            }
            send(player, true, entityId, teacherKey(teacher), Component.empty());
            return;
        }
        start(player, entityId, kind, stage);
    }

    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        PANELS.remove(player.getUUID());
        LAST_ACTION.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PANELS.clear();
        LAST_ACTION.clear();
    }

    // ------------------------------------------------------------------ start

    private static void start(ServerPlayer player, int entityId, int kindOrdinal,
            int stage) {
        LWTrialRules.Kind kind = LWTrialRules.Kind.values()[kindOrdinal];
        Entity entity = player.serverLevel().getEntity(entityId);
        String teacher = entity == null ? "" : teacherKey(entity);
        if (teacher.isEmpty() || !LWTrialRules.kinds(teacher, raceKey(player))
                .contains(kind)) {
            reopen(player, entityId, teacher, LWLang.text("trial.refused"));
            return;
        }
        StatsData data = data(player);
        boolean gatesPass = LWGodKiRules.ready(gatesMap(player, data));
        int activeStage = activeStage(kind, data);
        if (activeStage <= 0) {
            reopen(player, entityId, teacher, LWLang.text("trial.earned"));
            return;
        }
        LWTrialRules.Stats stats = stats(player, data);
        List<LWTrialRules.Need> unmet = LWTrialRules.unmet(kind, activeStage, stats);
        if (!gatesPass || !unmet.isEmpty()) {
            reopen(player, entityId, teacher, LWLang.text("trial.refused"));
            return;
        }
        // The instant grant is the one body that needs no bout: Sparking's
        // KIBITO path is RUNS.put + finish(true) - the grant itself.
        if (LWTrialRules.family(kind) == LWTrialRules.Family.INSTANT) {
            grant(player, LWTrialRules.grant(kind, 0));
            reopen(player, entityId, teacher, LWLang.text("trial.won"));
            return;
        }
        // The bout families land with T7c (edge/blade), T7d (stance/absorb) and
        // T7e (control) - an accepted start refuses honestly until then.
        reopen(player, entityId, teacher, LWLang.text("trial.notwired"));
    }

    private static void reopen(ServerPlayer player, int entityId, String teacher,
            Component notice) {
        send(player, true, entityId, teacher,
                notice.copy().withStyle(ChatFormatting.RED));
    }

    private static void grant(ServerPlayer player, LWTrialRules.Grant grant) {
        StatsData data = data(player);
        if (data == null || data.getSkills() == null) return;
        if (data.getSkills().getMaxSkillLevel(grant.skill()) < grant.level()) {
            data.getSkills().registerDefaultSkill(grant.skill(), grant.level());
        }
        data.getSkills().setSkillLevel(grant.skill(), grant.level());
        NetworkHandler.sendToTrackingEntityAndSelf(new ProgressionSyncS2C(player), player);
        NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
        player.displayClientMessage(LWLang.text("trial.earned.granted",
                grant.skill(), grant.level()), false);
    }

    // ------------------------------------------------------------------ view

    private static void send(ServerPlayer player, boolean open, int entityId,
            String teacher, Component notice) {
        Panel panel = PANELS.get(player.getUUID());
        UUID token = panel == null ? new UUID(0L, 0L) : panel.token();
        List<Row> rows = List.of();
        if (open) {
            rows = rows(player, data(player), teacher);
        }
        LWNetwork.sendTrialMenu(player, new LWTrialMenuPacket(open, token, notice,
                entityId, teacher, rows));
    }

    private static List<Row> rows(ServerPlayer player, StatsData data, String teacher) {
        List<Row> rows = new ArrayList<>();
        if (data == null) return rows;
        String race = raceKey(player);
        List<Req> gates = gateReqs(player, data);
        boolean gatesPass = LWGodKiRules.ready(gatesMap(player, data));
        LWTrialRules.Stats stats = stats(player, data);
        for (LWTrialRules.Kind kind : LWTrialRules.kinds(teacher, race)) {
            int stage = activeStage(kind, data);
            boolean earned = stage <= 0;
            Component name = LWLang.text("trial.kind."
                    + kind.name().toLowerCase(Locale.ROOT));
            List<Req> reqs = new ArrayList<>(gates);
            if (!earned) {
                for (LWTrialRules.Need need : LWTrialRules.unmet(kind, stage, stats)) {
                    reqs.add(new Req(false,
                            LWLang.text("trial.need." + need.key())));
                }
            }
            int status = earned ? Row.DONE
                    : gatesPass && reqs.stream().allMatch(Req::met) ? Row.READY
                    : Row.LOCKED;
            rows.add(new Row(kind.ordinal(), stage, name, status, reqs));
        }
        return rows;
    }

    /**
     * The shared gate lines every trial row copies: ki control, the release
     * window, then whatever else is unmet - the god ki menu's basics logic on
     * the trial packet's own Req type.
     */
    private static List<Req> gateReqs(ServerPlayer player, StatsData data) {
        Map<String, Boolean> free = new java.util.LinkedHashMap<>(gatesMap(player, data));
        List<Req> out = new ArrayList<>();
        out.add(new Req(Boolean.TRUE.equals(free.remove("req.kicontrol")),
                LWLang.text("req.kicontrol")));
        out.add(new Req(Boolean.TRUE.equals(free.remove("req.max_release")),
                LWLang.text("req.max_release")));
        if (LWGodKiRules.ready(free)) {
            out.add(new Req(true, LWLang.text("req.free")));
        } else {
            free.forEach((key, met) -> {
                if (!met) out.add(new Req(false, LWLang.text(key)));
            });
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    /** The nearest entity within the window whose NPC key is a known teacher. */
    private static Entity nearestTeacher(ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(LWTrialRules.WINDOW_DISTANCE);
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : player.serverLevel().getEntitiesOfClass(Entity.class, box,
                e -> e != null && e.isAlive() && !e.isRemoved()
                        && e != player)) {
            String key = teacherKey(entity);
            if (key.isEmpty() || !TEACHERS.contains(key)) continue;
            double distance = entity.distanceToSqr(player);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entity;
            }
        }
        return best;
    }

    /** The NPC key a live entity resolves to, lower-case ("" when unresolvable). */
    static String teacherKey(Entity entity) {
        if (entity == null) return "";
        try {
            String key = NpcDispositionService.resolveNpcKey(entity);
            return key == null ? "" : norm(key);
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String raceKey(ServerPlayer player) {
        StatsData data = data(player);
        if (data == null || data.getCharacter() == null) return "";
        String race = data.getCharacter().getRaceName();
        return race == null ? "" : norm(race);
    }

    /** The stage a kind currently offers (0 when earned or not stage-based). */
    static int activeStage(LWTrialRules.Kind kind, StatsData data) {
        if (data == null || data.getSkills() == null) return -1;
        return switch (kind) {
            case CELL_NAMEK -> LWTrialRules.sampleStage(
                    data.getSkills().getSkillLevel("piccolobiodata"));
            case CELL_FROST -> LWTrialRules.sampleStage(
                    data.getSkills().getSkillLevel("friezabiodata"));
            case SUPER17 -> LWTrialRules.hellStage(
                    data.getSkills().getSkillLevel("hellfusion"));
            case GOLDEN -> data.getSkills().getSkillLevel("frostgodforms") >= 1 ? 0 : 1;
            case BLACK -> data.getSkills().getSkillLevel("frostgodforms") >= 2 ? 0 : 1;
            default -> data.getSkills().getSkillLevel(
                    LWTrialRules.grant(kind, 0).skill()) >= LWTrialRules.grant(kind, 0).level()
                    ? 0 : 1;
        };
    }

    /** The pure stats view over DMZ's capability (the needs model's input). */
    static LWTrialRules.Stats stats(ServerPlayer player, StatsData data) {
        return new LWTrialRules.Stats() {
            @Override public int skill(String id) {
                return data != null && data.getSkills() != null
                        ? data.getSkills().getSkillLevel(id) : 0;
            }

            @Override public int mastery(String group, String form) {
                if (data == null || data.getCharacter() == null) return 0;
                return (int) data.getCharacter().getFormMasteries()
                        .getMastery(group, form);
            }

            @Override public boolean questDone(String questId) {
                return data != null && data.getPlayerQuestData() != null
                        && data.getPlayerQuestData().isQuestCompleted(questId);
            }

            @Override public String race() {
                return raceKey(player);
            }

            @Override public boolean hasTail() {
                return data != null && data.getCharacter() != null
                        && data.getCharacter().isHasSaiyanTail();
            }

            @Override public boolean hasDivineKi() {
                return LWGodKiManager.divine(data);
            }

            @Override public boolean androidUpgraded() {
                return data != null && data.getStatus() != null
                        && data.getStatus().isAndroidUpgraded();
            }

            @Override public String activeForm() {
                if (data == null || data.getCharacter() == null
                        || !data.getCharacter().hasActiveForm()) return "";
                String form = data.getCharacter().getActiveForm();
                return form == null ? "" : norm(form);
            }
        };
    }

    /** The gates as a plain map for the ready check. */
    private static Map<String, Boolean> gatesMap(ServerPlayer player, StatsData data) {
        return LWGodKiManager.gates(player, data);
    }

    private static String norm(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    /** The player's DMZ stats, or null. */
    private static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }
}
