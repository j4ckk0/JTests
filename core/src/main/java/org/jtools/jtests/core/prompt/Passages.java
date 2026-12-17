package org.jtools.jtests.core.prompt;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * A long text cut into passages — the user guide by its headings and paragraphs, a site's map by its pages — and the
 * passages a question's words name, as many as a model's prompt can take. Words are compared by their first letters,
 * accents aside, so that a French question finds an English passage when the words are near ("exporter", "export").
 */
public final class Passages {

    /** A passage, and the headings it is under ("Export and import"), the site map's page ("/cart.html"), or none. */
    public record Passage(String heading, String text) {
        /** The passage as the model reads it: its heading first, in brackets. */
        public String quoted() { return heading.isEmpty() ? text : "[" + heading + "] " + text; }
    }

    /** How many letters of a word are compared: "export", "exporter" and "exported" are one word. */
    static final int KEY_LETTERS = 5;
    /** The longest passage: a longer paragraph is cut, its first part kept. */
    static final int MOST_PASSAGE = 1_500;

    /** Words that say nothing of what a question is about. */
    private static final Set<String> SAYING_NOTHING = Set.of("the", "and", "for", "with", "you", "your", "can", "what", "which", "where",
            "when", "how", "does", "this", "that", "from", "are", "was", "were", "have", "has", "into", "about", "there", "their", "they",
            "them", "then", "than", "will", "would", "should", "could", "also", "only", "just", "its", "not", "but", "all", "any", "each",
            "more", "most", "some", "such", "very", "our", "out", "why", "who", "here", "it's", "les", "des", "une", "est", "sont", "pour",
            "avec", "que", "qui", "quoi", "quel", "quelle", "quels", "quelles", "comment", "combien", "dans", "sur", "par", "pas", "plus",
            "mes", "mon", "tes", "ton", "ses", "son", "nos", "vos", "leur", "leurs", "cette", "ces", "elle", "ils", "elles", "nous",
            "vous", "faut", "peut", "puis", "sert", "fait", "faire", "est-ce", "ont", "aux", "page", "pages");

    /**
     * A French question's words as the English guide says them, by their first letters: the words of JTests' own
     * vocabulary whose French is no near cognate ("données", "data").
     */
    private static final java.util.Map<String, String> IN_ENGLISH = java.util.Map.ofEntries(java.util.Map.entry("donne", "data"),
            java.util.Map.entry("envoi", "send"), java.util.Map.entry("envoy", "send"), java.util.Map.entry("enreg", "saved"),
            java.util.Map.entry("film", "movie"), java.util.Map.entry("films", "movie"), java.util.Map.entry("montr", "show"),
            java.util.Map.entry("plan", "map"), java.util.Map.entry("etape", "step"), java.util.Map.entry("conne", "login"),
            java.util.Map.entry("navig", "brows"), java.util.Map.entry("lance", "run"), java.util.Map.entry("execu", "run"),
            java.util.Map.entry("dossi", "folde"), java.util.Map.entry("espac", "works"), java.util.Map.entry("telec", "downl"),
            java.util.Map.entry("cle", "key"), java.util.Map.entry("passe", "passw"), java.util.Map.entry("suppr", "delet"),
            java.util.Map.entry("effac", "delet"), java.util.Map.entry("lien", "link"), java.util.Map.entry("liens", "link"),
            java.util.Map.entry("bouto", "butto"), java.util.Map.entry("verif", "check"), java.util.Map.entry("rappo", "repor"),
            java.util.Map.entry("ordin", "compu"), java.util.Map.entry("fenet", "windo"));

    /** The map's lines about the map itself — when it was made, by which model —, which a model takes for the site's. */
    private static final java.util.regex.Pattern ABOUT_THE_MAP = java.util.regex.Pattern.compile(
            "Analysed by JTests|Every page its links|Not analysed yet|Purposes and other names written by|\"Analyse the site\" renews");

    private Passages() {}

    /**
     * A markdown text cut at its headings, its blank lines, and each item of a list or row of a table, every passage
     * under the headings above it but the document's title ("The workspace › Export and import").
     */
    public static List<Passage> ofMarkdown(String markdown) {
        List<Passage> passages = new ArrayList<>();
        List<String> headings = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (String line : markdown.split("\\R")) {
            boolean heading = line.matches("#{1,6}\\s.*");
            boolean starts = line.matches("(?:[-*]|\\d+\\.|\\|)\\s.*");
            if (heading || line.isBlank() || starts) add(passages, headings, text);
            if (heading) {
                int level = line.indexOf(' ');
                while (headings.size() >= level) headings.removeLast();
                while (headings.size() < level - 1) headings.add("");
                headings.add(line.substring(level).strip());
            } else if (!line.isBlank() && !line.matches("\\|[\\s:|-]+\\|?\\s*")) {
                text.append(text.isEmpty() ? "" : " ").append(line.strip());
            }
        }
        add(passages, headings, text);
        return passages;
    }

    /** A site's map cut into its pages, each under its address, and its notes; what comes before them — what the site is — first. */
    public static List<Passage> ofSiteMap(String markdown) {
        List<Passage> passages = new ArrayList<>();
        String heading = "";
        StringBuilder text = new StringBuilder();
        for (String line : markdown.split("\\R")) {
            if (line.startsWith("### ") || line.startsWith("## ")) {
                if (!text.isEmpty()) passages.add(new Passage(heading, cut(text.toString().strip())));
                text.setLength(0);
                // a page under its address; the user's notes under "Notes"
                heading = line.substring(line.indexOf(' ')).strip();
            } else if (!line.isBlank() && !line.startsWith("# ") && !ABOUT_THE_MAP.matcher(line).lookingAt()) {
                text.append(line.strip()).append('\n');
            }
        }
        if (!text.isEmpty()) passages.add(new Passage(heading, cut(text.toString().strip())));
        return passages;
    }

    /**
     * The passages that share most words with the question, best first, as many as fit in {@code maxChars}: none
     * when the question names nothing they say. {@code first} passages are kept whatever they say, ahead of the rest.
     */
    public static List<Passage> chosen(String question, List<Passage> passages, int first, int maxChars) {
        Set<String> asked = words(question);
        for (String word : List.copyOf(asked)) if (IN_ENGLISH.containsKey(word)) asked.add(IN_ENGLISH.get(word));
        List<Passage> chosen = new ArrayList<>();
        int[] used = {0};
        passages.stream().limit(first).forEach(passage -> keep(chosen, passage, used, maxChars));
        if (asked.isEmpty()) return chosen;
        int[] scores = passages.stream().mapToInt(passage -> score(asked, passage)).toArray();
        IntStream.range(first, passages.size()).filter(i -> scores[i] > 0).boxed()
                .sorted(Comparator.comparingInt((Integer i) -> -scores[i]).thenComparingInt(i -> i))
                .forEach(i -> keep(chosen, passages.get(i), used, maxChars));
        return chosen;
    }

    /** The passages chosen, as the model reads them: one a paragraph. */
    public static String text(List<Passage> passages) {
        return String.join("\n\n", passages.stream().map(Passage::quoted).toList());
    }

    /** The words of a text that say what it is about, each by its first letters, accents aside. */
    static Set<String> words(String text) {
        String plain = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        Set<String> words = new HashSet<>();
        for (String word : plain.split("[^\\p{L}\\p{N}]+")) {
            if (word.length() < 3 || SAYING_NOTHING.contains(word)) continue;
            words.add(word.length() > KEY_LETTERS ? word.substring(0, KEY_LETTERS) : word);
        }
        return words;
    }

    /** How many of the question's words the passage says; those its heading says count twice. */
    private static int score(Set<String> asked, Passage passage) {
        Set<String> heading = words(passage.heading()), text = words(passage.text());
        int score = 0;
        for (String word : asked) score += (heading.contains(word) ? 2 : 0) + (text.contains(word) ? 1 : 0);
        return score;
    }

    private static void keep(List<Passage> chosen, Passage passage, int[] used, int maxChars) {
        int size = passage.quoted().length() + 2;
        if (used[0] + size > maxChars) return;
        chosen.add(passage);
        used[0] += size;
    }

    private static void add(List<Passage> passages, List<String> headings, StringBuilder text) {
        if (text.isEmpty()) return;
        // the document's title, its one level-1 heading, names no part of it
        String heading = String.join(" › ", headings.stream().skip(1).filter(name -> !name.isEmpty()).toList());
        passages.add(new Passage(heading, cut(text.toString())));
        text.setLength(0);
    }

    private static String cut(String text) {
        return text.length() > MOST_PASSAGE ? text.substring(0, MOST_PASSAGE).strip() + " …" : text;
    }
}
