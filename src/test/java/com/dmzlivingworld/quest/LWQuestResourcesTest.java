package com.dmzlivingworld.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Issue #15 Q2: the five faction-request archetype quests must stay
 * structurally valid for DragonMineZ's QuestParser - required fields present,
 * one inert placeholder objective, the never-met prerequisite that stops the
 * quest tree from starting them manually, and empty engine rewards until the
 * owner tunes reward content. Translation keys must exist too, or the tree
 * renders raw key strings.
 */
class LWQuestResourcesTest {

    private static final List<String> KEYS = List.of(
            "lw_provisions", "lw_materials", "lw_war_stockpile", "lw_reparations", "lw_patrol");

    @Test
    void archetype_quests_parse_and_stay_locked() throws IOException {
        final JsonObject lang = loadLang();
        for (final String key : KEYS) {
            final JsonObject quest = loadQuest(key);
            assertEquals(key, quest.get("id").getAsString(), key + ": id must match its file");
            assertEquals("SIDEQUEST", quest.get("type").getAsString(), key + ": type");
            assertEquals("livingworld", quest.get("category").getAsString(), key + ": category");
            assertEquals("TREE_OR_NPC", quest.get("claim_mode").getAsString(),
                    key + ": claim mode must allow the engine reward path without an NPC");

            // One inert objective: unknown types become PlaceholderObjective,
            // which the engine never advances on its own.
            assertEquals(1, quest.getAsJsonArray("objectives").size(), key + ": objective count");
            final JsonObject objective = quest.getAsJsonArray("objectives").get(0).getAsJsonObject();
            assertEquals("LW_PROGRESS", objective.get("type").getAsString(),
                    key + ": objective type must stay inert");
            assertEquals(100, objective.get("count").getAsInt(),
                    key + ": percent scale - the mirror writes 0-100 into this required count");

            // Never-met QUEST prerequisite: pqd.isQuestCompleted("lw_manual_lock")
            // is always false, so the tree renders but cannot start the record.
            final JsonObject conditions = quest.getAsJsonObject("prerequisites");
            assertEquals("AND", conditions.get("operator").getAsString(), key + ": operator");
            final JsonObject lock = conditions.getAsJsonArray("conditions").get(0).getAsJsonObject();
            assertEquals("QUEST", lock.get("type").getAsString(), key + ": lock type");
            assertEquals("lw_manual_lock", lock.get("questId").getAsString(), key + ": lock quest id");

            // Reward routing ships now; content is an owner tuning call (#15).
            assertTrue(quest.has("rewards") && quest.getAsJsonArray("rewards").isEmpty(),
                    key + ": rewards must stay empty until tuned");

            // Translation keys resolve in our lang file.
            for (final String field : new String[] { "title", "description" }) {
                final String langKey = quest.get(field).getAsString();
                assertTrue(lang.has(langKey), key + ": missing lang key " + langKey);
            }
        }
    }

    private static JsonObject loadQuest(final String key) throws IOException {
        final String resource = "/dmzlivingworld/quests/" + key + ".json";
        try (InputStream in = LWQuestBridge.class.getResourceAsStream(resource)) {
            assertNotNull(in, "bundled quest resource missing: " + resource);
            final Reader reader = new java.io.InputStreamReader(in, StandardCharsets.UTF_8);
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static JsonObject loadLang() throws IOException {
        final Path lang = locateRepoRoot().resolve(Path.of("src", "main", "resources",
                "assets", "dmzlivingworld", "lang", "en_us.json"));
        assertTrue(Files.isRegularFile(lang), "lang file not found at " + lang.toAbsolutePath());
        try (Reader reader = Files.newBufferedReader(lang, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    /**
     * Walks up from the working directory to the repo root - under Stonecutter the
     * test runs from the node project (versions/&lt;node&gt;), not the repo root.
     */
    private static Path locateRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int i = 0; i < 8 && dir != null; i++) {
            if (Files.isDirectory(dir.resolve(Path.of("src", "main", "java")))) return dir;
            dir = dir.getParent();
        }
        return Path.of("").toAbsolutePath();
    }
}
