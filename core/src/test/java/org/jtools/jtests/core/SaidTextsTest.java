package org.jtools.jtests.core;

/*-
 * #%L
 * JTests core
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
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * JTests' sentences (said.properties, said_fr.properties): the same keys in both languages, each with the same values
 * {0}, {1}…, every key a sentence of the program asks for there, and every key there asked for.
 */
class SaidTextsTest {

    private static final String BUNDLE = "/org/jtools/jtests/core/said";
    private static final Pattern VALUE = Pattern.compile("\\{\\d+}");
    private static final Pattern LITERAL = Pattern.compile("\"([a-z][A-Za-z]*(?:\\.[A-Za-z]+)+)\"");

    @Test
    void theFrenchSentencesHaveTheEnglishKeysEachWithItsValues() throws IOException {
        Map<String, String> english = entries(BUNDLE + ".properties");
        Map<String, String> french = entries(BUNDLE + "_fr.properties");
        assertEquals(new TreeSet<>(english.keySet()), new TreeSet<>(french.keySet()), "the same keys in both languages");
        List<String> unlike = english.keySet().stream().filter(key -> !values(english.get(key)).equals(values(french.get(key)))).toList();
        assertEquals(List.of(), unlike, "each French sentence has the values of its English one");
        List<String> uncounted = english.keySet().stream()
                .filter(key -> key.endsWith(".one") && !english.containsKey(key.substring(0, key.length() - 4) + ".other")).toList();
        assertEquals(List.of(), uncounted, "each count has its two forms");
    }

    @Test
    void theProgramAsksOnlyForKeysTheCatalogueHasAndEveryKeyIsAsked() throws IOException, URISyntaxException {
        Map<String, String> english = entries(BUNDLE + ".properties");
        Set<String> areas = english.keySet().stream().map(key -> key.substring(0, key.indexOf('.'))).collect(Collectors.toSet());
        Set<String> asked = new TreeSet<>();
        // every module's sources: the browser module says the login's sentences
        Path project = Path.of(SaidTextsTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).resolve("../../..").normalize();
        List<Path> sources;
        try (Stream<Path> modules = Files.list(project)) {
            sources = modules.map(module -> module.resolve("src/main/java")).filter(Files::isDirectory).toList();
        }
        assertTrue(sources.size() > 1, "the modules' sources are found: " + sources);
        for (Path source : sources) try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher literal = LITERAL.matcher(Files.readString(file));
                while (literal.find()) {
                    String key = literal.group(1);
                    if (areas.contains(key.substring(0, key.indexOf('.')))) asked.add(key);
                }
            }
        }
        List<String> missing = asked.stream()
                .filter(key -> !english.containsKey(key) && !english.containsKey(key + ".one")).toList();
        assertEquals(List.of(), missing, "every key the program asks for is in said.properties");
        List<String> unused = english.keySet().stream()
                .filter(key -> !asked.contains(key) && !asked.contains(key.replaceFirst("\\.(one|other)$", ""))).toList();
        assertEquals(List.of(), unused, "every key of said.properties is asked for");
    }

    @Test
    void aSentenceIsWrittenInTheLanguageReadingIt() {
        Said said = Said.of("builder.valueReplaced", "Alice", "Bob", Said.count("steps.named", 2, Said.of("numbers.list", "3", 5)));
        assertEquals("“Alice” is now “Bob” in steps 3 and 5.", said.english());
        assertEquals("« Alice » devient « Bob » dans les étapes 3 et 5.", said.in(Locale.FRENCH));
        assertEquals("“Alice” is now “Bob” in steps 3 and 5.", said.in(Locale.GERMAN), "a language JTests does not speak: English");
        assertEquals("Steps 3 to 5 done again: they are steps 6 to 8.",
                Said.of("builder.duplicatedMany", Said.of("numbers.range", 3, 5), Said.of("numbers.range", 6, 8)).english());
    }

    @Test
    void whatJTestsDidNotWriteIsScrubbedWhereverItIsInASentence() {
        Said said = Said.sentences(Said.asIs("secret here"), Said.of("builder.findingFor", "type secret"));
        Said clean = said.scrubbed(text -> text.replace("secret", "•••"));
        assertEquals("••• here Finding the step for “type •••”…", clean.english());
        assertEquals("••• here Recherche de l’étape pour « type ••• »…", clean.in(Locale.FRENCH));
    }

    private static List<String> values(String text) {
        List<String> found = new ArrayList<>();
        Matcher value = VALUE.matcher(text);
        while (value.find()) found.add(value.group());
        return found.stream().sorted().distinct().toList();
    }

    /** A .properties file's entries in their order, each key once only, no line continued. */
    private static Map<String, String> entries(String resource) throws IOException {
        String text;
        try (InputStream in = SaidTextsTest.class.getResourceAsStream(resource)) {
            assertTrue(in != null, resource + " is on the class path");
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Map<String, String> entries = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            assertTrue(!line.endsWith("\\"), "no line continued: " + line);
            int equals = line.indexOf('=');
            String key = line.substring(0, equals).strip();
            assertTrue(entries.put(key, line.substring(equals + 1)) == null, "a key once only: " + key);
        }
        return entries;
    }
}
