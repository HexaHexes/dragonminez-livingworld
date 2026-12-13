package com.dmzlivingworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dmzlivingworld.client.LWLang;
import org.junit.jupiter.api.Test;

/**
 * The speech-key wire format: the client decodes these exact prefixes and
 * separators, so a change here silently breaks NPC dialogue localization.
 */
class LWLangEncodingTest {

    @Test
    void speechKeyWrapsTheEscapePrefix() {
        assertEquals("\\u0001lw:label.faction_word.king",
                LWLang.speechKey("label.faction_word.king"));
    }

    @Test
    void speechKeyAppendsTheFallbackAfterTheSeparator() {
        assertEquals("\\u0001lw:label.faction_word.king\\u0002King",
                LWLang.speechKey("label.faction_word.king", "King"));
    }

    @Test
    void factionNameKeyBuildsAPerWordPattern() {
        final String key = LWLang.factionNameKey("King Frieza");
        assertTrue(key.startsWith(LWLang.speechKey("label.faction_name.parts_2")),
                "expected the parts_2 speech key, got: " + key);
        assertTrue(key.contains("%s %s"), "expected a two-slot pattern, got: " + key);
    }

    @Test
    void factionNameKeyLeavesBlankNamesEmpty() {
        assertEquals("", LWLang.factionNameKey("   "));
        assertEquals("", LWLang.factionNameKey(null));
    }
}
