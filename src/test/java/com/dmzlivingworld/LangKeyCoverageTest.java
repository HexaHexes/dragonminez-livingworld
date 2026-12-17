package com.dmzlivingworld;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every literal key passed to {@code LWLang.text/string} in the sources must
 * exist in {@code en_us.json} - a missing key renders as the raw
 * {@code dmzlivingworld.*} string in game. Dynamic (concatenated) keys are
 * out of scope; this guards the fixed ones.
 */
class LangKeyCoverageTest {

    private static final Pattern KEY =
            Pattern.compile("LWLang\\.(?:text|string)\\(\\s*\"([^\"]+)\"");

    @Test
    void everyLiteralLangKeyIsTranslated() throws IOException {
        final Path sources = locateRepoRoot().resolve(Path.of("src", "main", "java"));
        assertTrue(Files.isDirectory(sources),
                "sources not found at " + sources.toAbsolutePath());
        final JsonObject lang = loadLang();
        final List<String> missing = new ArrayList<>();
        int found = 0;
        try (var stream = Files.walk(sources)) {
            for (final Path file : (Iterable<Path>) stream
                    .filter(p -> p.toString().endsWith(".java"))::iterator) {
                final String text = Files.readString(file, StandardCharsets.UTF_8);
                final Matcher matcher = KEY.matcher(text);
                while (matcher.find()) {
                    final String literal = matcher.group(1);
                    // A literal ending in '.' is a prefix completed at runtime
                    // (text("...tab." + index)) - only complete keys count.
                    if (literal.endsWith(".")) {
                        continue;
                    }
                    found++;
                    final String key = "dmzlivingworld." + literal;
                    if (!lang.has(key)) {
                        missing.add(file.getFileName() + ": " + key);
                    }
                }
            }
        }
        // Non-vacuous: the mod has well over a hundred fixed keys.
        assertTrue(found > 100, "expected to scan many keys, found " + found);
        assertTrue(missing.isEmpty(), "missing translations: " + missing);
    }

    private static JsonObject loadLang() throws IOException {
        final Path lang = locateRepoRoot().resolve(Path.of("src", "main", "resources",
                "assets", "dmzlivingworld", "lang", "en_us.json"));
        assertTrue(Files.isRegularFile(lang), "lang file not found at " + lang);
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
