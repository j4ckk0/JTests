package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
 * %%
 * Copyright (C) 2026 - 2027 jtools.org
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * The page's texts: the same keys in English and in French, each French text with the values of its English one, and
 * the page's sources (frontend/src/app) asking only for keys the catalogue has — and leaving no English of their own,
 * in a template's text or a sentence of their code.
 */
class PageTextsTest {

    private static final String BUNDLE = "/org/jtools/jtests/api/texts";
    /** The page's sources, found from this class's own folder: api/target/test-classes, whatever the working directory. */
    private static final Path PAGE = page();
    /** A key, as the page writes it: 'area.name', the area one of the catalogue's. */
    private static final Pattern LITERAL = Pattern.compile("'([a-z][A-Za-z0-9]*(?:\\.[A-Za-z0-9]+)+)'");
    /** A key asked as a count: `| tn` or tn('…'). */
    private static final Pattern COUNTED = Pattern.compile("'([a-z][A-Za-z0-9.]+)'\\s*\\|\\s*tn\\b|\\btn\\(\\s*'([a-z][A-Za-z0-9.]+)'");
    /** A key built from pieces, which no check can follow: 'runs.status.' + status, `runs.${…}`. */
    private static final Pattern BUILT = Pattern.compile("'[a-z][A-Za-z0-9]*\\.(?:[A-Za-z0-9]+\\.)*'\\s*\\+|`[a-z][A-Za-z0-9]*\\.[^`]*\\$\\{");
    private static final Pattern VALUE = Pattern.compile("\\{\\d+}");
    /** Words a template may show as they are, in any language: names. */
    private static final Set<String> NAMES = Set.of("JTests", "Playwright", "JUnit", "Java", "Maven", "Gradle", "Ollama", "Claude",
            "Anthropic", "llama.cpp", "GGUF", "gguf", "Qwen", "Chrome", "Edge", "Chromium", "Node.js", "TypeScript", "API", "URL",
            "OpenAI", "GitHub", "Hugging", "Face", "JSON", "Markdown", "CSS", "id");

    @Test
    void theFrenchTextsHaveTheEnglishKeysEachWithItsValues() throws IOException {
        Map<String, String> english = entries(BUNDLE + ".properties");
        Map<String, String> french = entries(BUNDLE + "_fr.properties");
        assertEquals(new TreeSet<>(english.keySet()), new TreeSet<>(french.keySet()), "the same keys in both languages");
        List<String> unlike = english.keySet().stream()
                .filter(key -> !values(english.get(key)).equals(values(french.get(key))))
                .toList();
        assertEquals(List.of(), unlike, "each French text has the values {0}, {1}… of its English one");
        List<String> uncounted = english.keySet().stream()
                .filter(key -> key.endsWith(".one") && !english.containsKey(key.substring(0, key.length() - 4) + ".other"))
                .toList();
        assertEquals(List.of(), uncounted, "a count's text has both forms, .one and .other");
    }

    @Test
    void thePageAsksOnlyForKeysTheCatalogueHasAndEveryKeyIsAsked() throws IOException {
        Map<String, String> english = entries(BUNDLE + ".properties");
        Set<String> areas = english.keySet().stream().map(key -> key.substring(0, key.indexOf('.'))).collect(Collectors.toSet());
        Set<String> asked = new TreeSet<>();
        Set<String> counted = new TreeSet<>();
        Map<String, List<String>> built = new TreeMap<>();
        for (Path file : sources()) {
            String text = Files.readString(file);
            Matcher literal = LITERAL.matcher(text);
            while (literal.find()) {
                String key = literal.group(1);
                if (areas.contains(key.substring(0, key.indexOf('.')))) asked.add(key);
            }
            Matcher count = COUNTED.matcher(text);
            while (count.find()) counted.add(count.group(1) != null ? count.group(1) : count.group(2));
            Matcher piece = BUILT.matcher(text);
            while (piece.find()) built.computeIfAbsent(name(file), f -> new ArrayList<>()).add(piece.group());
        }
        assertEquals(Map.of(), built, "a key is written whole, so that this test can follow it");
        List<String> missing = asked.stream()
                .filter(key -> !counted.contains(key) && !english.containsKey(key))
                .collect(Collectors.toList());
        counted.stream()
                .filter(key -> !english.containsKey(key + ".one") || !english.containsKey(key + ".other"))
                .forEach(key -> missing.add(key + ".one/.other"));
        assertEquals(List.of(), missing, "every key the page asks for is in the catalogue");
        List<String> unused = english.keySet().stream()
                .filter(key -> !asked.contains(key) && !asked.contains(key.replaceFirst("\\.(one|other)$", "")))
                .toList();
        assertEquals(List.of(), unused, "every key of the catalogue is asked for by the page");
    }

    @Test
    void thePageShowsNoEnglishOfItsOwn() throws IOException {
        Map<String, List<String>> english = new TreeMap<>();
        for (Path file : sources()) {
            String text = Files.readString(file);
            List<String> found = new ArrayList<>();
            for (String template : templates(file, text)) found.addAll(wordsIn(template));
            if (file.toString().endsWith(".ts")) found.addAll(sentencesIn(text));
            if (!found.isEmpty()) english.put(name(file), found);
        }
        assertEquals(Map.of(), english, "the page's words are its texts' (| t, | tn, TextsService.t)");
    }

    /** The page's sources: its components, templates and services; not its specs nor what only they use. */
    private static List<Path> sources() throws IOException {
        assertTrue(Files.isDirectory(PAGE), "the page's sources are at " + PAGE.toAbsolutePath());
        try (Stream<Path> files = Files.walk(PAGE)) {
            return files.filter(file -> file.toString().endsWith(".ts") || file.toString().endsWith(".html"))
                    .filter(file -> !file.toString().endsWith(".spec.ts"))
                    .filter(file -> !file.getFileName().toString().startsWith("testing"))
                    .sorted()
                    .toList();
        }
    }

    private static Path page() {
        try {
            Path classes = Path.of(PageTextsTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return classes.resolve("../../../frontend/src/app").normalize();
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String name(Path file) {
        return PAGE.relativize(file).toString().replace('\\', '/');
    }

    /** A component's template: an .html file whole, or what a .ts file's `template:` holds. */
    private static List<String> templates(Path file, String text) {
        if (file.toString().endsWith(".html")) return List.of(text);
        List<String> templates = new ArrayList<>();
        Matcher inline = Pattern.compile("template:\\s*`([^`]*)`").matcher(text);
        while (inline.find()) templates.add(inline.group(1));
        return templates;
    }

    /**
     * The words a template shows as they are: its text between tags, and its attributes a person reads. What a
     * {@code <code>} element holds is code (a step's action, a path), the same in every language.
     */
    private static List<String> wordsIn(String template) {
        List<String> found = new ArrayList<>();
        Matcher attribute = Pattern.compile("\\s(title|placeholder|aria-label|alt|label|newLabel|filterLabel|consequence|what)=\"([^\"]*)\"")
                .matcher(template);
        while (attribute.find()) {
            if (shown(attribute.group(2))) found.add(attribute.group(1) + "=\"" + attribute.group(2) + "\"");
        }
        String text = template.replaceAll("(?s)<!--.*?-->", " ")
                .replaceAll("(?s)<code>.*?</code>", " ")
                .replaceAll("(?s)\\{\\{.*?}}", " ")
                .replaceAll("<[a-zA-Z/][^>\"]*(?:\"[^\"]*\"[^>\"]*)*>", " ")
                .replaceAll("@[a-z]+(?: [a-z]+)?\\s*(?:\\((?:[^()]|\\((?:[^()]|\\([^()]*\\))*\\))*\\))?\\s*\\{", " ")
                .replaceAll("[{}]", " ");
        for (String line : text.split("\\n")) {
            if (shown(line)) found.add(line.strip());
        }
        return found;
    }

    /**
     * A sentence the code holds for people to read: a capital, a space, or the dots of something under way. A line
     * ending with « // names » holds names, which no language translates.
     */
    private static List<String> sentencesIn(String code) {
        List<String> found = new ArrayList<>();
        String outsideTemplates = code.replaceAll("(?s)(template|styles):\\s*`[^`]*`", "");
        for (String line : outsideTemplates.split("\\n")) {
            String trimmed = line.strip();
            if (trimmed.startsWith("*") || trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("import ")) continue;
            // a line that holds names, not words: "Smoke, Checkout2"
            if (trimmed.endsWith("// names")) continue;
            String code1 = trimmed.replaceAll("\\s//\\s.*$", "");
            Matcher literal = Pattern.compile("'([^'\\\\]*(?:\\\\.[^'\\\\]*)*)'").matcher(code1);
            while (literal.find()) {
                String value = literal.group(1);
                if (value.matches("[A-Z][a-z].*\\s.*") || value.matches(".*[a-z]…") || value.matches("[A-Z][a-z]+…?")
                        && !value.matches("[A-Z][a-z]+[A-Z].*")) {
                    if (shown(value)) found.add("'" + value + "'");
                }
            }
        }
        return found;
    }

    /**
     * Whether a piece of text shows a word that is no name: one of two letters or more. An example address, path or
     * model tag alone ({@code https://shop.example.com/login}, {@code /home/you/model.gguf}, {@code qwen2.5:7b}) or a
     * Java class name ({@code SmokeTests}) is a name.
     */
    private static boolean shown(String text) {
        String alone = text.strip();
        if (alone.matches("[a-z][a-z0-9+.-]*://\\S+|/\\S+|[a-z0-9][a-z0-9.-]*:[a-z0-9.]+") || alone.matches("[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]*)+")) return false;
        Matcher word = Pattern.compile("[\\p{L}][\\p{L}’'.-]*[\\p{L}]").matcher(text);
        while (word.find()) {
            if (!NAMES.contains(word.group())) return true;
        }
        return false;
    }

    /** A .properties file's entries in their order, each key once only. */
    private static Map<String, String> entries(String resource) throws IOException {
        String text;
        try (InputStream in = PageTextsTest.class.getResourceAsStream(resource)) {
            assertTrue(in != null, resource + " is on the class path");
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> keys = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) continue;
            assertTrue(!line.endsWith("\\"), "no line continued in " + resource + ": " + line);
            keys.add(trimmed.split("[=:]", 2)[0].strip());
        }
        List<String> twice = keys.stream().filter(key -> keys.indexOf(key) != keys.lastIndexOf(key)).distinct().toList();
        assertEquals(List.of(), twice, "each key once in " + resource);
        Properties properties = new Properties();
        properties.load(new StringReader(text));
        Map<String, String> entries = new LinkedHashMap<>();
        for (String key : keys) entries.put(key, properties.getProperty(key));
        return entries;
    }

    private static Set<String> values(String text) {
        Set<String> values = new TreeSet<>();
        Matcher value = VALUE.matcher(text);
        while (value.find()) values.add(value.group().toLowerCase(Locale.ROOT));
        return values;
    }
}
