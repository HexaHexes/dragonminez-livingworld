package com.dmzlivingworld.compat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every shipped mixin config must list classes that exist under its declared
 * package, and every MixinConfigs manifest entry must name a config file that
 * actually ships. FML reads these from the packaged jar manifest and fails
 * boot with {@code InvalidMixinException: The specified mixin '<pkg>.<name>'
 * was not found} when the two drift - exactly what the identity rename (#50)
 * did to {@code livingworld.sparking.mixins.json}, and exactly what no dev run
 * sees, because dev never loads the jar manifest. The suite walks the source
 * tree the way {@link LangKeyCoverageTest} does, so it runs as plain JVM.
 */
class MixinConfigCoverageTest {

    private static final String[] ENTRY_GROUPS = {"mixins", "client", "server"};

    @Test
    void everyMixinConfigEntryExistsUnderItsDeclaredPackage()
            throws IOException {
        final Path root = locateRepoRoot();
        final Path resources = root.resolve(Path.of("src", "main", "resources"));
        final Path sources = root.resolve(Path.of("src", "main", "java"));
        assertTrue(Files.isDirectory(resources),
                "resources not found at " + resources.toAbsolutePath());
        final List<Path> configs = new ArrayList<>();
        try (var stream = Files.walk(resources)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().contains("mixins")
                            && p.toString().endsWith(".json"))
                    .forEach(configs::add);
        }
        assertFalse(configs.isEmpty(),
                "no mixin configs found under " + resources.toAbsolutePath());
        final List<String> missing = new ArrayList<>();
        for (final Path config : configs) {
            final JsonObject json = JsonParser.parseString(
                            Files.readString(config, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            final String pkg = json.has("package")
                    ? json.get("package").getAsString()
                    : "";
            assertFalse(pkg.isEmpty(),
                    config.getFileName() + " declares no package");
            final Path pkgDir = sources.resolve(pkg.replace('.', '/'));
            for (final String group : ENTRY_GROUPS) {
                if (!json.has(group)) {
                    continue;
                }
                final JsonArray entries = json.getAsJsonArray(group);
                for (final JsonElement entry : entries) {
                    final String name = entry.getAsString();
                    if (!Files.isRegularFile(pkgDir.resolve(name + ".java"))) {
                        missing.add(config.getFileName() + ": " + pkg + "."
                                + name);
                    }
                }
            }
        }
        assertTrue(missing.isEmpty(),
                "mixin entries with no source file under their declared "
                        + "package: " + missing);
    }

    @Test
    void everyManifestMixinConfigNameShipsAJsonFile() throws IOException {
        final Path root = locateRepoRoot();
        final Path resources = root.resolve(Path.of("src", "main", "resources"));
        final List<String> advertised = new ArrayList<>();
        advertised.addAll(manifestNames(
                resources.resolve(Path.of("META-INF", "MANIFEST.MF"))));
        advertised.addAll(manifestNames(root.resolve("build.forge.gradle")));
        assertFalse(advertised.isEmpty(),
                "no MixinConfigs declaration found in the manifest sources");
        final List<String> absent = new ArrayList<>();
        for (final String name : advertised) {
            if (!Files.isRegularFile(resources.resolve(name))) {
                absent.add(name);
            }
        }
        assertTrue(absent.isEmpty(),
                "MixinConfigs advertises config files that do not ship: "
                        + absent);
    }

    /**
     * The MixinConfigs values declared by one manifest source: the resource
     * MANIFEST.MF line, or the jar manifest block in build.forge.gradle.
     *
     * @param file the file to read
     * @return the comma-split config file names, empty if none declared
     * @throws IOException if the file cannot be read
     */
    private static List<String> manifestNames(final Path file)
            throws IOException {
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        final String text = Files.readString(file, StandardCharsets.UTF_8);
        final Matcher matcher = Pattern
                .compile("MixinConfigs[\"']?\\s*:\\s*[\"']?([^\"'\\r\\n]+)")
                .matcher(text);
        final List<String> names = new ArrayList<>();
        while (matcher.find()) {
            for (final String name : matcher.group(1).split(",")) {
                names.add(name.trim());
            }
        }
        return names;
    }

    /**
     * @return the repository root, located the way the sibling coverage tests
     *     do - walking up until src/main/java is found
     */
    private static Path locateRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int i = 0; i < 8 && dir != null; i++) {
            if (Files.isDirectory(dir.resolve(Path.of("src", "main", "java")))) {
                return dir;
            }
            dir = dir.getParent();
        }
        return Path.of("").toAbsolutePath();
    }
}
